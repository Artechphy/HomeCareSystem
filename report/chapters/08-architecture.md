# 8 系统架构模型

> 版本说明：本章已按 2026-12-29 四模块完整集成主干（提交 `002bbc2`）校准应用装配、跨模块只读桥接与 ADR 状态。

本系统面向四人并行开发与强事务一致性诉求，采用**模块化单体（Modular Monolith）**架构。前后端物理统一并完成四模块集成后，后端收敛为单一 Maven 工程（`backend/`），前端收敛为单一 Vite 工程（`frontend/`），底层共用单一 PostgreSQL 16 实例并严格按业务域隔离 27 张表的写入所有权。

## 8.1 应用架构

系统应用架构如图 8-1 所示，自上而下分为三角色交互壳与业务插件层、公共鉴权与 API 接入层、四大业务领域模块层以及共享契约/数据访问层：

1. **前端微插件化应用层**：`frontend/src/` 提供统一的三角色（`ELDER` / `WORKER` / `ADMIN`）适老化交互壳、参数化路由导航（`navigate(routeId, params?)`）与公共 API 客户端（`src/api/client.ts`）；四大业务模块均已通过 `src/views/<领域>/plugin.tsx` 注册为 `LIVE` 真实插件（`m1_platform`、`m2_dispatch`、`m3_fulfillment`、`m4_contract`），由 `moduleRegistry.ts` 自动发现并按固定顺序加载；`LIVE_API` 模式下自动清理旧离线 `localStorage` 数据，运行时通过 `/api/common/health` 与 `/api/common/modules` 暴露 4 个后端模块的真实装配状态。
2. **后端四大业务域与单向依赖**：
   - **M1 平台底座（`platform`）**：负责账号认证、三角色档案、服务目录、劳务技能，以及两项跨模块受限只读桥接——当次上门受限资料（`GET /api/m1/orders/{orderId}/contact`，强制 `Cache-Control: no-store`）与两轨统一账单聚合（`GET /api/m1/settlements`，基于 `SettlementQueryProvider` 聚合 M2 按次与 M4 周期账单），对外暴露 `M1PlatformFacade`。
   - **M2 派单与时间资源（`dispatch`）**：独占全域时间资源表，负责劳务可用段、组合服务预约、R/F/L 可解释自动派单、JDBC 保存点并发重试、退单重派与按次结算，对外暴露 `TimeResourceFacade`、`ReservationFacade` 与 `ONCE_ORDER` 结算查询提供者。
   - **M3 统一工单履约（`fulfillment`）**：承接临时与合同双轨上门任务，负责幂等建单、6 位一次性 HMAC 服务码核验签到、完工确认、异常裁决与评价，对外暴露 `WorkOrderFacade`、`FulfillmentFacade`。
   - **M4 长期合同与月薪（`agreement`）**：负责有限期合同双签、全期时间占用与批量建单、改约/请假/暂停/恢复/解除重排（保留已批准请假）与月度固定薪资/人工复核，对外暴露 `ContractFacade`、`CONTRACT_PERIOD` 结算查询提供者与 `/api/m4/*` 路由。
3. **无循环依赖的跨模块协作**：编排方（M2 / M4 的命令服务）通过 `com.homecare.contract` 中的 Java Facade 调用 M3 写接口建单；M3 在事务内反向校验来源与双锁时，仅依赖独立的只读 Reader 接口，严禁反向回调 M2/M4 命令服务；M1 通过只读 `SettlementQueryProvider` 与 `WorkOrderFacade` 完成跨轨读聚合，从架构层面杜绝循环依赖与跨表直写。

![图 8-1 系统应用架构图](../assets/diagrams-img/fig-8-1-app-arch.png)

**图 8-1 系统应用架构图**（图源：`report/assets/diagrams-src/fig-8-1-app-arch.mmd`）

## 8.2 技术架构

系统技术架构与模块化单体部署结构如图 8-2 所示。全部运行版本号以 `backend/pom.xml`、`frontend/package.json` 及 `docker-compose.yml` 实装配置为准：

- **技术栈真值**：后端采用 **JDK 21**、**Spring Boot 3.2.5**（较早期 `ADR-001` 设想的 `3.3.x` 微调为实际验证稳定的 `3.2.5`，已纳入成员确认清单）、**MyBatis-Plus 3.5.6** 与 **Apache Maven**；前端采用 **React 19.1**、**TypeScript 5.8**、**Vite 6.3/6.4** 与 **pnpm**；关系数据库采用 **PostgreSQL 16**（Docker 容器化运行，启用 `btree_gist` 扩展）。
- **物理统一后的分层分包结构**：后端源码根 `com.homecare` 以技术层为一级包（`controller`、`service`、`mapper`、`entity`、`domain`、`repository`、`config`、`spi`），各技术层内部按 `platform`、`dispatch`、`fulfillment`、`agreement` 四个业务域划分子包；`auth`、`common/api`、`contract` 作为公共底座集中管理，启动类 `HomeCareApplication` 统一扫描装配。定时维护任务通过 `homecare.m2/m3/m4.scheduler-enabled` 统一开关控制（默认关闭，防止隔离验收与演示环境产生非预期漂移）。
- **跨模块同事务与幂等保障**：
  - 编排入口统一声明 `@Transactional(rollbackFor = Exception.class)`，下游 Facade 写服务加入当前 Spring 事务，**禁止跨模块内部 HTTP 调用、禁止 `REQUIRES_NEW` 嵌套独立事务、禁止异步建单与吞掉异常**，确保临时派单与合同全期排班满足“全部生效或全部回滚”。
  - M2 多候选派单在单次尝试内使用 JDBC 保存点（`PROPAGATION_NESTED`）隔离 PostgreSQL `23P01` 排他冲突，避免单候选竞争失败污染外层事务；双方时间锁在事务内按 `(serviceDate, ownerId, startTime, visitId)` 全局排序加锁；建单统一采用 `idempotency_key = sourceType:visitId` 与规范化 UTF-8 JSON 数组 `SHA-256` 载荷摘要防重放。
- **统一接口契约与数据规范**：全局统一 API 响应信封（`code`、`message`、`data`、`timestamp`、`traceId`）；错误码按模块分段（公共 `10000–10999`、M1 `11000–11999`、M2 `12000–12999`、M3 `13000–13999`、M4 `14000–14999`，其中时间资源冲突 `12003`、合同排期冲突 `14003`）；OpenAPI 规范与 Spring Controller 全部 59 条端点经自动化脚本 100% 覆盖核对；业务时区统一 `Asia/Shanghai`，业务日与 `HH:mm` 独立传输，事件时间采用带偏移 ISO-8601，金额统一 `BigDecimal` / `numeric(10,2)`。

![图 8-2 系统技术与模块化单体部署架构图](../assets/diagrams-img/fig-8-2-tech-arch.png)

**图 8-2 系统技术与模块化单体部署架构图**（图源：`report/assets/diagrams-src/fig-8-2-tech-arch.mmd`）

## 8.3 安全架构

居家养老场景涉及老人住址、上门时段与履约争议，系统在认证、授权、现场核验与隐私保护四个层面构建了纵深安全架构（如图 8-3 所示）：

1. **无状态身份识别 + 实时数据库鉴权**：JWT 仅用于辨认请求主体身份；`AuthInterceptor` 在每次请求时实时查询数据库加载最新账号角色与状态，强制校验端点角色白名单、账号处于 `ACTIVE` 状态以及目标资源的归属权（如老人仅可查本人预约与工单，劳务仅可查本人指派与可接时段），两轨账单与分页查询先按授权范围过滤后再分页。
2. **凭证隔离与最小权限展示**：用户口令哈希独立存放于 `sys_user_credential`，与 `m1_user` 业务资料物理隔离；受限上门资料仅允许当次 `PENDING_VISIT`/`IN_SERVICE` 的被指派劳务在服务当日按需拉取（`Cache-Control: no-store`），前端首页绝不内联展示住址、电话或明文服务码，弹窗关闭或切换角色立即清空状态；退单响应仅返回原 `RETURNED` 指派，避免向原劳务泄露接替人员信息；已鉴权请求收到 `401` 触发重新登录、`409` 自动刷新状态，管理员禁止自停用且**严禁代签合同、代签到或代确认完工**。
3. **一次性 HMAC 服务码防泄露与防爆破**：老人仅可在当天 `PENDING_VISIT` 且位于 `[开始前 15 分钟, 结束)` 内签发随机 6 位服务码（保留前导零），有效期取 10 分钟与窗口结束时间的较早值；服务端以独立密钥计算工单绑定的 HMAC 摘要落库（`code_digest`），明文仅在签发当次响应返回，严禁写入 DTO 列表、日志或异常堆栈；劳务核码连续错误 5 次立即失效（失败计数先落库再报错），核码成功或状态离开 `PENDING_VISIT` 时由数据库约束强制清空摘要。

![图 8-3 系统安全与三角色权限隔离架构图](../assets/diagrams-img/fig-8-3-security-arch.png)

**图 8-3 系统安全与三角色权限隔离架构图**（图源：`report/assets/diagrams-src/fig-8-3-security-arch.mmd`）

## 8.4 质量属性与关键架构决策

为兼顾课程工期内的开发效率、并发数据一致性、可解释性与隐私安全，系统围绕 6 项架构决策记录（`ADR-001` 至 `ADR-006`）完成了关键质量权衡，汇总如表 8-1 所示。严格区分“已实装验证”与“小组评审状态”：`ADR-001` 与 `ADR-002` 已正式冻结（Accepted，其中 `ADR-001` 的 `3.2.5` 小版本微调已列入成员确认清单）；`ADR-003` 至 `ADR-006` 均已按既定规则实装并通过 E1–E7 自动化验收，但最终评审状态仍如实保持 `Proposed`，待四位成员本人签认后定稿（见 `harness/acceptance/member-signoff.md`）。

**表 8-1 关键架构决策与质量属性权衡表**

| 决策编号 | 核心质量属性 | 采用方案与设计机制 | 舍弃的替代方案及权衡代价 | 评审状态与实装说明 |
| :--- | :--- | :--- | :--- | :--- |
| **ADR-001** 技术栈与单体装配 | 可维护性、协作效率 | Java 21 + Spring Boot 3 + MyBatis-Plus + React 19 + 单 PG16 模块化单体，物理统一后按技术层+领域分包 | 微服务多库拆分（分布式事务复杂、4 人课程工期协作成本过高） | **Accepted**；实装 Spring Boot `3.2.5`（较初版 `3.3.x` 微调，待成员签认） |
| **ADR-002** 结算归属与聚合 | 数据一致性、低耦合 | M2 独占 `m2_once_settlement`、M4 独占 `m4_period_settlement`，M1 通过 `GET /api/m1/settlements` 统一只读 `SettlementRecordDTO` 按角色聚合 | 双模块直写同一张结算表（易引发 DDL 冲突与重复结算） | **Accepted**；两轨后端聚合（含缺轨 `503`）与三端前端账单均已实测闭环 |
| **ADR-003** 时间窗与双锁语义 | 强一致性、并发安全 | 单日左闭右开 `[start, end)`、分钟粒度、无缓冲；PG16 `btree_gist` 排他双锁，临时与合同先到先得；老人冲突 `409/12003` 与劳务无候选分流 | 业务层先查后写（存在并发双占风险）或系统自动平移/压缩窗口（违背老人自主决定权） | **Proposed（待小组签认）**；已实装并通过 E3 双轨并发实测 |
| **ADR-004** 服务码双向履约 | 隐私安全、可追溯性 | 老人现场签发 6 位一次性 HMAC 服务码（15 分钟窗/10 分钟失效/5 次上限）+ 劳务签退 + 老人完工确认 + 退单响应隔离新劳务 | 持续 GPS 定位或人脸识别（隐私采集过重且不证明实际服务质量） | **Proposed（待小组签认）**；已实装并通过 E1/E4/E6/E7 实测 |
| **ADR-005** 可解释自动派单 | 公平性、可解释性 | 技能交集与可用段硬过滤 + 归一化评分 `50R + 30F + 20L`（评价/熟悉度/7日空闲度），落库分项理由，竞争失败按 JDBC 保存点试下一人 | 仅靠档案文本 `availableSummary` 或无授权地址距离匹配（不可靠且越权） | **Proposed（待小组签认）**；R/F/L 落库与保存点并发重试已通过 E1/E3/E4 实测 |
| **ADR-006** 合同全排与月薪 | 原子性、风险可控 | 仅支持有限期合同，双签后单事务全期占锁与建单；已批准请假跨改约默认保留；异常月不自动扣款，转人工复核并留痕 | 按月延迟展开（易在履约中途爆发不可解冲突）或系统自动扣薪（缺少争议裁决依据） | **Proposed（待小组签认）**；全排、请假保留、改约与月薪复核已通过 E2/E5/E6 实测 |
