# 系统与工程架构

实际工程是模块化单体。JDK 21、Spring Boot 3.2.5、MyBatis-Plus 3.5.6、Maven、PostgreSQL 16；前端 React 19、TypeScript 5.8、Vite 6、pnpm。版本真值分别在 [pom.xml](../backend/pom.xml)、[package.json](../frontend/package.json) 和 [lockfile](../frontend/pnpm-lock.yaml)。ADR-001 原已接受，Boot 3.3.x 与实装 3.2.5 差异仍待确认。

## 模块与依赖

```mermaid
flowchart LR
 UI[React 三端壳及插件] --> Core[Spring MVC / 公共鉴权]
 Core --> M1[身份与目录]
 Core --> M2[派单与资源]
 Core --> M3[工单与履约]
 Core --> M4[合同与月薪]
 M2 & M4 --> M1
 M4 --> M2
 M2 & M4 --> M3
 M3 -. 来源及双锁只读核验 .-> M2 & M4
 M1 & M2 & M3 & M4 --> PG[(同一 PG16 数据源 / 分表所有权)]
```

| 模块 | 写入责任 | 对外能力 |
|---|---|---|
| M1 | sys_/m1_ 账号、档案、目录和技能 | 登录授权、用户/服务/技能摘要、按权限只读聚合 |
| M2 | m2_ 可用段、预约、指派、时间占用、按次结算 | TimeResourceFacade、ReservationFacade、按次账 |
| M3 | m3_ 工单、快照、履约、事件、异常、评价 | WorkOrderFacade、FulfillmentFacade |
| M4 | m4_ 合同、变更、计划、发生项、周期结算 | ContractFacade、周期账 |

后端 [backend](../backend/) 是标准 Maven 单工程，`src/main/java/com/homecare` 以技术层为一级包，`controller`、`service`、`mapper`、`entity`、`domain`、`repository`、`config`、`spi` 内按 platform、dispatch、fulfillment、agreement 划分。`auth`、`common/api`、`contract` 为公共能力；启动类 `com.homecare.HomeCareApplication` 扫描 `com.homecare`，Mapper 扫描 `com.homecare.mapper` 子包。各业务领域提供 HomeCareModuleDescriptor，跨领域调用直接使用 `contract` 中的 Java Facade。装配与场景验证见 [Harness 状态](../harness/status.md)。测试替身限定于测试用途；测试源码集中在 `backend/src/test/java`。

前端 [frontend](../frontend/) 是单一 Vite 工程，角色壳和通用 API 客户端位于 `src`，业务插件位于 `src/views/<领域>/plugin.tsx`，自动发现并按原模块 ID 和固定顺序加载；统一源码别名 `@/`。三端通过实时客户端访问业务接口，演示模式单独验证。运行状态以 /api/common/health 和 /api/common/modules 及真实请求为准。

M4 按上述技术层放入 `agreement` 子包，前端进入 `src/views/agreement`，数据库仍使用 `backend/src/main/resources/db/agreement`；公共契约继续使用 `contract`，保留 `/api/m4/*` 及 `m4_contract` 运行时 ID。

[应用 SQL](../backend/src/main/resources/db/) 按 platform、dispatch、fulfillment、agreement 划分。目录名称不改变运行时模块 ID、表前缀或 API 路径。应用共用数据库和事务管理器，模块内外键保证本地关系，跨模块仅逻辑引用与 Facade 校验。按 M1→M2→M3→M4 导入已存在 SQL，测试环境使用 Harness 单独容器，禁止连接普通业务库。

## 公共安全与调用

JWT 只辨认身份；AuthInterceptor 每次加载实际账号角色、状态，校验端点角色、资源归属及 ACTIVE。业务时间 Asia/Shanghai，业务日期及 HH:mm 独立传输，事件为带偏移 ISO 时间；金额 BigDecimal/numeric(10,2)。ID 保持稳定、最多 32 字符。统一 API 信封 code、message、data、timestamp、traceId，分页先按授权过滤。错误码按模块区间划分。

同一事务内跨模块命令加入现有事务，读取独立来源 Reader 避免循环依赖。禁止直接写其他模块表、内部 HTTP、REQUIRES_NEW、异步建单、吞异常。事务、幂等及标识见 [flows](flows.md)。

开发入口为 [Harness](../harness/README.md)，接入时检查模块描述、真实 Bean、SQL、角色路由和验收。技术设计依据见 [decisions](decisions/README.md)，现状见 [status](../harness/status.md)。
