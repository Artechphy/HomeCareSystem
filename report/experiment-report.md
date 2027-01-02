# Home-Care 居家养老服务系统课程实验报告

> **说明**：本实验报告按[课程报告材料与要求](requirements.md)规定的四节结构（实验目的、实验环境、实验内容步骤与结果分析、讨论与反思）编写，全部测试数据、失败案例、复测结果与局限性均基于仓库实际运行记录，不虚构教师评分或成员签认。四模块成员本人签认与 `ADR-001`（`3.2.5`）/`ADR-003`–`006` 定稿仍以 [成员签认清单](../harness/acceptance/member-signoff.md) 为准。

---

## 一、实验目的

1. **验证领域建模与模块化单体落地的工程一致性**：检验居家养老双轨服务（临时预约 M2 与长期合同 M4）共用时间资源池（`m2_time_window_slot`）与统一履约工单（M3）在单库同事务约束下的正确性，避免双轨时间冲突、重复建单或跨轨重复计费。
2. **检验契约驱动协作与自动化回归防线**：在 4 人并行开发场景下，通过 OpenAPI 3.1 规范（59 个端点）、8 个共享 Java Facade 契约、PG16 物理约束脚本及隔离 Harness（E1–E7 联合场景 + Playwright 浏览器回归）验证接口、数据库与前端页面的一致性。
3. **以真实业务旅程与异常边界压力测试暴露系统缺口**：不仅验证“正常流程能跑通”，还重点检验并发抢窗、退单重派、服务下架、账号停用、签退超时边界、重启密钥失效、数据库断连恢复与独立备份恢复，形成客观的交付与上线准备度判断。

---

## 二、实验环境

| 项目 | 实际配置与版本 |
|---|---|
| 操作系统与架构 | macOS（Darwin 25.6.0，Apple Silicon arm64） |
| 后端运行时与构建工具 | OpenJDK 21.0.12.1、Apache Maven 3.9.16、Spring Boot 3.2.5、MyBatis-Plus 3.5.6 |
| 前端运行时与构建工具 | Node.js v22.22.3、pnpm 11.5.1、React 19.1.0、Vite 6.4.6、TypeScript ~5.8.3 |
| 数据库与容器隔离 | Docker 29.5.2、PostgreSQL 16.16（Alpine，含 `btree_gist` 扩展），由 Harness 动态绑定 loopback 端口隔离运行 |
| 自动化与浏览器测试 | Python 3.13.13、Playwright Chromium（1440×960 桌面及 320–1440px 响应式多断点）、`openapi-spec-validator 0.9.0` |
| 时区与固定时钟 | 业务统一采用 `Asia/Shanghai`（`+08:00`）；M3/M4 集成测试与 E1–E7 使用注入 `Clock` 推进时间，全程不修改宿主机系统时间 |
| 受测与修复基线 | 全项目验收基线：`main` `94e578055424bc6e9518a143299cf78181942962`；Phase A 止血修复分支：`fix/integration-phase-a-fixes` 与 `contract/align-phase-a-docs` |

---

## 三、实验内容、步骤与结果分析

### 3.1 静态工程健康度、契约与数据库约束检验

- **实验步骤**：在干净工作区执行 `./harness/run doctor` 与 `./harness/run check`，并通过 `uv run --with openapi-spec-validator==0.9.0` 补跑参考契约包完整 OpenAPI 3.1 Schema 校验。
- **实验结果**：
  1. **Maven 单测与集成测试**：`50/50` 全部通过（0 失败、0 跳过），覆盖 JWT 认证、M1 平台桥接、M3 履约核心与 M4 合同排期/月薪；同时识别出 M2 独立验证外置于内存脚本（`25/25` 通过），Maven 目录内尚未补齐 M2 数据库层单测。
  2. **数据库结构与约束**：4 个模块共 **27 张生产表**按 `platform → dispatch → fulfillment → agreement` 顺序与整包 SQL 导入均成功，4 份约束校验脚本与参考包并发锁测试全部通过。
  3. **契约与前端构建**：8 个共享 Java 契约与生产代码 100% 匹配，Spring Controller 与 OpenAPI 实现 **59/59** 全量覆盖，完整 OpenAPI 3.1 Schema + 12 份样例验证通过；前端 `tsc --noEmit && vite build` 零错误完成。

### 3.2 跨模块联合验收（E1–E7）与浏览器端到端回归

- **实验步骤**：执行 `./harness/run verify all`（每场景新建独立 PG16 库 + 真实 Spring HTTP + SQL 行数与禁止副作用断言），并执行 `HC_BROWSER=1` E1/E6、`three_portals_verify.py`、`frontend_closure_verify.py` 与 `roles.py`。
- **首轮实测结果与暴露问题**：
  - **纯 HTTP + PG16 层**：E1（临时预约与按次结算）、E2（长期合同与月结）、E3（双轨并发抢窗与回滚）、E4（退单重派与隐私隔离）、E5（改约差集预检与请假保留）、E6（争议裁决与异常月薪复核）、E7（三角色权限与隐私边界）**7/7 全部通过**。
  - **三端桌面首页回归**：`three_portals_verify.py` **43/43 通过**（实时联调、无内联电话住址、大字模式、KPI=环图、500 诚实报错、21 组首页视口零溢出、零 `pageerror`）。
  - **首轮暴露的 3 类浏览器回归失败（重要失败记录）**：
    1. `HC_BROWSER=1 ./harness/run verify E1` 与 `E6` 均在 `visit.py` 超时失败（根因：T05/Phase 3 将「JWT 实名登录」收进可折叠演示控制坞后，`visit.py` 未同步更新）；
    2. `roles.py` 同样因旧按钮文案与已废弃的 `'M2 契约 Mock'` 断言失败；
    3. `frontend_closure_verify.py` 在 2027-01-02 的干净库中失败于 `worker-withdraw-live`（根因：`DAY_AFTER = 2027-01-04` 恰与种子合同 C1 的第一个周一 `09:00–11:00` 锁槽冲突，被后端合法拦截 `409/12003`）。

### 3.3 深度业务边界、并发压测与持续运行实验

在常规 E1–E7 之外，围绕真实居家养老业务场景设计并执行了 73 项独立实测，暴露出多项此前自动化未覆盖的深层缺陷：

| 实验类别 | 关键实验操作 | 实测结果与量化数据 | 根因分析 |
|---|---|---|---|
| **M3 签退时间边界** | 准点签到工单（`12:07–12:08`），在约定结束 **1 分钟后**（`12:09`）填总结签退 | 直接被强判 `EXCEPTION(OVERTIME\|签退晚于约定结束 1 分钟)` | 禁止提前 1 秒且 `overtimeMinutes >= 1` 即判异常，正常签退窗口实际仅 59 秒（`HC-002`）。 |
| **M3 终止锁释放** | 管理员对异常工单裁决 `TERMINATE` 后直查 PG16 `m2_time_window_slot` | 残留 **2 条 `LOCKED` 槽位**，后续同窗预约被 `409/12003` 阻塞 | `ExceptionService.resolve` 未调用 `TimeResourceFacade.release`（`HC-006`）。 |
| **M2 并发取消 vs 退单** | 10 轮 2 线程 `Barrier` 正面并发 `POST /cancel` 与 `POST /return` | **10/10 轮触发 `HTTP 500/10500`**（日志确认 `PSQLException: ERROR: deadlock detected`） | `cancel` 先锁预约再锁指派，`giveBack` 锁序相反，构成 AB-BA 死锁（`HC-003`）。 |
| **M2 中等数据性能** | 注入 331 条可用时段 + 350 条锁槽后，4 并发×20 样本测 5 个接口 | `POST /m2/reservations/preview` 从 `p50 3.54ms` 恶化至 **`36.36ms`（10.3 倍退化）** | `JdbcM2Store` 全表拉取且 `CandidateRanker` 7 日循环重复全扫（`HC-018`）。 |
| **前端深度交互与视觉** | 遍历三端 16 条路由、390px 移动端视觉截屏、深链跳转与断网模拟 | ① 老人端「我的日程」漏 `IN_SERVICE`，签到后工单消失（`HC-004`）；② 390px「找服务」右侧 300px 面板遮挡压垮左侧列表（`HC-005`）；③ M4 费用跳薪资 Tab 100% 落回合同总览（`HC-014`）；④ 劳务首页仍显过时「M2 待补」提示（`HC-020`）；⑤ 老人 `18px` 字体变量未生效、浏览器后退退至 `about:blank`、断网静默切回离线 Mock（`HC-015`/`022`）。 | 仅测首页 `scrollWidth` 掩盖了子页视觉遮挡；`M4ContractView` 首次挂载 `useEffect([userId])` 覆盖 `routeParams`；`App.tsx` 使用 `replaceState` 且在状态更新器内写入 hash 副作用。 |
| **持续运行与灾难恢复** | 纯空库启动、开启真实 `@Scheduled` 调度、重启密钥对比、PG 暂停 3s、`pg_dump` 恢复 | ① 空库 27 表 0 用户无开户/首管引导（`HC-001`）；② 开调度后 M2 按次结算（10s）与 M3 缺勤扫描（66s）均真实自动落库；③ 默认随机密钥重启导致旧 JWT `401` 且未过期服务码 `400/13004` 失效，配固定环境变量密钥后均 `200` 存活（`HC-008`）；④ PG 暂停恢复后自动重连无损；⑤ `pg_dump` 62,179B 导入新库 27 表行数 0 差异。 | 调度器默认全关且密钥未强制 fail-fast；数据库层连接池恢复与逻辑备份机制可靠。 |

### 3.4 Phase A 止血修复与复测对照

针对课程答辩与提交的高感知阻断项，实施了 Phase A 修复并完成全量复测：

| 修复项 | 修复措施 | 复测结果 |
|---|---|---|
| `HC-002`（M3 签退宽限） | 新增可配置 `homecare.m3.checkout-grace-minutes`（默认 15 分钟），同步补充 `M3FulfillmentIntegrationTest.t07` | 晚 5 分钟签退正常转 `PENDING_CONFIRM`，晚 20 分钟准确记 `OVERTIME` |
| `HC-006`（终止释锁） | `ExceptionService.resolve` 的 `TERMINATE` 分支同事务调用 `TimeResourceFacade.release` | 单测与独立 PG16 实测确认 `remaining_LOCKED=0` |
| `HC-004`（老人日程服务中） | `FulfillmentView.tsx` `ElderPanel` 补齐「服务中工单」分组及详情/报异常入口 | 核码签到后老人日程明确展示 `服务中工单（1）` |
| `HC-005`（390px 找服务页） | 移除 JSX 内联双栏样式，改由 `.elder-services-grid` 在 `<1024px` 单栏折叠 | 390px 实测 `stacked=True`、宽度 `[360, 360]`、视觉无遮挡 |
| `HC-014`/`020`/`022`（深链、收入、适老化与历史栈） | 修复 `M4ContractView` 切人判定；劳务首页接入 `/api/m1/settlements`；绑定 `body` 至 `--portal-body-size`（18px）、持久化 `a11yMode`、高对比度覆写硬编码渐变、路由改 `pushState` 并消除状态更新器内 hash 副作用 | 9/9 项 Playwright 复验全绿（`18px`、`go_back` 准确返回、大字刷新留存、高对比度白底黑边、`周期薪资` Tab 直达、无过时提示） |
| `HC-025`（脚本与启动竞态） | 更新 `visit.py`/`roles.py` 适配新版演示坞，`frontend_closure_verify.py` 动态避开种子周一，`run.py` 增加 TCP `psql SELECT 1` 就绪双检 | `verify all` 7/7、`HC_BROWSER=1` E1 & E6、`frontend_closure_verify.py` 15/15、`roles.py` 全部绿灯通过 |

---

## 四、讨论与反思

### 4.1 关键架构取舍评估
1. **单库模块化单体 + 数据库级物理兜底的价值**：实践证明，将跨轨时间排他（PG16 `btree_gist`）与幂等唯一索引下沉到数据库，在 E3 与多轮并发抢窗中牢牢守住了“零重复占槽、零重复入账”的底线；而应用层一旦疏忽锁序（如 `cancel` 与 `giveBack` 的 AB-BA 死锁）或漏调跨模块释放（`TERMINATE` 锁泄漏），单靠单测替身难以察觉，必须依靠真实库集成测试与并发压测兜底。
2. **“自动化全绿”不等于“真实可用”**：首轮验收前主干虽宣称 E1–E7 与首页 43 项全绿，但固定时钟掩盖了 59 秒签退窗口陷阱，只测首页 `scrollWidth` 掩盖了 390px 子页视觉遮挡，静态日期种子导致跨日运行 `frontend_closure_verify.py` 失效。高质量验收必须结合真实时间推进、视觉截图复核与跨模块异常组合测试。

### 4.2 已知局限与后续演进方向
- **课程验收与真实试运行的鸿沟**：完成 Phase A 修复后，系统在本地 Harness 下已满足课程答辩的核心闭环演示要求（尚余 4 名成员本人验收签认与 ADR 定稿）；但要支持多人服务器持续部署演示（Phase B），仍须修复 `HC-003`（AB-BA 死锁）、`HC-007`（定时任务开启与 M4 月结补跑）、`HC-008`（强制固定密钥）、`HC-015`（禁静默离线 Mock）与 `HC-016`（Dockerfile/Nginx/CORS 外部化）；要进入真实社区试运行（Phase C），还须补齐完整账号生命周期（`HC-001`/`009`）、非终态异常解套（`HC-010`）以及课程明确排除的真实支付核销、消息通知触达、通勤时间缓冲与真实老年群体实地可用性研究。
