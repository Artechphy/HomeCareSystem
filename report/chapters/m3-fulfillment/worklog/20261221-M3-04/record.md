# M3-04 履约凭证查询、评价与统计

- 开始：2026-12-21T22:17:12+08:00 · feat/m3-fulfillment · 起点 64b0927 （起点有工作区改动）
- 分工与计划：成员三负责；本记录对应任务表 M3-04（FulfillmentQueryService：rate、history、contractEvidence，以及 /api/m3 只读查询）与测试 M3-T10–T11，同时记录本模块对外契约文档 contracts/m3-fulfillment/fulfillment-contract.md 的交付。依赖履约与评分数据；验收条件为评价每单唯一、两种来源的完整履约读取同结构证据、月界按服务日归属。
- 报告位置：实验三 5 8 9
- 需求与设计：用例 F4（确认后单独评价，重复评价保留首次结果）、F6（结算模块按发生标识读取状态、实耗、评价、异常类别，缺凭证不按正常完成处理）；后端设计 04「只读凭证」节（contractEvidence 按服务日期落入 [from,to) 取数，缺失由 M4 对照计划识别；history 只计算 COMPLETED，评分均值为该劳务全部有效评分，熟悉度按双方共同完单数，无评分 reviews=0）；数据表 m3_rating（主键 order_id，评分 1–5）与 m3_fulfillment_record；契约见 contracts/m3-fulfillment/fulfillment-contract.md 第 2.2、3、5 节。
- 环境：同 M3-01（Windows 11、JDK 21.0.13.1+2、Maven 3.9.14、PostgreSQL 16 本地 55432，隔离 schema 导入 M1+M3 脚本）；测试用内存来源/时间锁替身与可控时钟；前端为 Vite 6.4.6 构建的 frontend/modules/m3_fulfillment 插件。

## 过程与取舍

`FulfillmentQueryService` 同时承担两件事：① 对外实现 `FulfillmentFacade` 供 M4/结算读取：`evidence(Key)` 返回 `Evidence(Order, checkinAt, checkoutAt, confirmedAt, exceptionKinds, rating)`，缺失时刻为 null；`contractEvidence(contractId, from, to)` 按 `service_date` 半开区间 `[from, to)` 取该合同全部工单证据，空区间或参数为空返回空列表；`history(elderId, workerId)` 通过 `RatingMapper.averageWorkerRating / countWorkerRatings / countCompletedTogether` 计算评价均值（无评分为 0.0）、评价数与共同完单数（仅 COMPLETED）。② 为 `/api/m3` 提供只读查询：listOrders 按角色收窄（ELDER 仅本人、WORKER 仅本人、ADMIN 全量），支持 status/serviceDate/sourceType 过滤与分页，默认按服务日期与开始时间倒序；detail/record/events 统一走 `requireVisible`，非参与方返回 13002；recordView 省略未发生字段；events 按时间升序返回仅追加审计，不暴露服务码摘要。

评价 `rate`（在 FulfillmentService 中）：要求本人老人、状态 `COMPLETED`、有确认时间；`m3_rating` 以 order_id 为主键保证每单仅一次，重复评价返回 13008 并保留首次结果；评分 1–5、评论 ≤500 字；评价不改工单状态，写独立评价表与审计。

测试与实现中修复的问题：t10 并发取消与签到用例需并行两线程抢同一工单，早期实现因 `Ids` 长度超限失败，修复后通过；`jdbc.queryForList` 参数写法与断言 `data` 字段结构按实际响应 envelope 调整；t11 月界断言使用服务日 2026-12-31 与 2027-01-01 两张工单验证 `[2026-12-01, 2027-01-01)` 与 `[2027-01-01, 2027-02-01)` 的归属。

契约文档：contracts/m3-fulfillment/fulfillment-contract.md 记录模块边界、跨模块 Java 门面（WorkOrderFacade、FulfillmentFacade 及 fail-closed 兜底）、12 条 HTTP 接口的角色/权限/请求体/响应、视图字段与枚举、业务规则摘要、错误码 13001–13009、状态机、六张表与约束、配置项、前端插件与合并待对齐事项。

- 实现定位：backend/.../m3/service/FulfillmentQueryService.java、service/FulfillmentService.java（rate）、service/OrderViewAssembler.java、mapper/RatingMapper.java、mapper/TransitionMapper.java、web/M3Controller.java（`GET /api/m3/orders`、`/orders/{id}`、`/record`、`/events`、`POST /orders/{id}/rating`）；contracts/m3-fulfillment/fulfillment-contract.md；frontend/modules/m3_fulfillment/FulfillmentView.tsx 中老人端「已完成与评价」、DetailDialog（凭证与事件时间线）。未实现部分：面向结算的外部结算单生成不在 M3 职责内；履约统计仅提供评价均值/次数/共同完单数，未提供按周期的汇总报表页面。
- 差异说明：开发包 TypeScript 客户端把 Record 写作 FulfillmentRecord，本模块 HTTP 返回字段与该客户端类型一致，仅 Java 视图类命名为 RecordView。

## 验证

### 2026-12-21T22:39:00+08:00 首次
- 场景与版本：feat/m3-fulfillment，HEAD 64b0927 + 工作区改动；真实 PostgreSQL 16 隔离 schema（导入 M1+M3 脚本）；U-ELDER-01、U-WORKER-01、U-ADMIN-01 等演示账号（口令脱敏）；来源与时间锁为内存替身、时钟为 MutableClock。
- 步骤与预期：`mvn -f backend/core/pom.xml test`。预期 t10：同一工单老人评价两次，首次成功、第二次 13008 且仅一条评价；并发执行「来源取消」与「劳务签到」，恰好一个成功、另一个被拒，工单不处于矛盾状态；t11：临时预约与合同两种来源各走完整正常履约（签到 → 签退 → 确认 → 评价），`evidence` 返回同结构证据（含实耗与评分），`contractEvidence(contractId, 2026-12-01, 2027-01-01)` 只含 12 月服务日的工单，`history` 的均值与次数仅统计有效评价。
- 实际与证据：surefire 报告（2026-12-21 22:39）M3FulfillmentIntegrationTest 11 例全部通过，含 t10_ratingUniqueAndConcurrentCancelVersusCheckIn、t11_bothSourcesEvidenceHistoryAndContractMonthBoundary；与 M1 共 21 例 0 失败。
- 结果：通过

### 2026-12-21T22:40:00+08:00 契约与前端复核
- 场景与版本：同工作区；contracts/m3-fulfillment/fulfillment-contract.md 已写入并逐项对照 M3Controller、OrderViewAssembler、六张表 SQL 与 04-backend-design 的 HTTP 清单；前端 m3Api.ts 类型与 Java 视图字段逐字段比对，并通过 TypeScript 严格检查与 vite build。
- 步骤与预期：核对接口路径、角色注解、权限码、错误码取值、视图字段名（orderId、items.serviceName、record.rating、case.decision 等）与枚举取值一致；核对 check-ownership 白名单。
- 实际与证据：12 条 HTTP 接口、9 个错误码（13001–13009）、3 个枚举与 Java 源码一致；`m3Api.ts` 中 OrderStatus/CaseKind/ReviewDecision/VisitView/RecordView/AuditView/CaseView 与后端序列化字段一致；前端模块三文件位于 frontend/modules/m3_fulfillment/，未改动 frontend/shell/ 与 backend/core/。
- 结果：通过

### 2026-12-21T22:40:00+08:00 跨模块真实依赖联调
- 场景与版本：M2（feat/m2-dispatch）与 M4 尚未合入 develop，当前 evidence / contractEvidence / history 由集成测试中的真实数据库写入数据验证，未与 M2/M4 真实 Bean 在同一 Spring 上下文中联调。
- 步骤与预期：M2/M4 合入后启动应用，M2/M4 注入 `WorkOrderFacade / FulfillmentFacade` 真实调用，按验收表 E1、E2、E3、E6 复测建单、合同证据与争议流程。
- 实际与证据：未执行；当前仅有 fail-closed 兜底自动配置启动验证（M1OfflineWiringTest）与单测替身验证。
- 结果：未验证

## 交接

- 实际进度：截至 2026-12-21T22:40+08:00，只读查询、评价、统计门面、契约文档与对应测试完成；跨模块联调待 M2/M4 合入后进行。对下游影响：M4 可按合同号与月份区间调用 `contractEvidence`，缺失凭证由 M4 对照周期计划识别；结算读取 `Evidence` 时须以状态与异常类别决定是否按正常完成处理。
- 结果分析与讨论：评价唯一性由 `m3_rating` 主键而非应用层计数保证，并发下也只会落一条；`history` 的均值按劳务全部有效评分而非仅共同完单，与设计 04 一致；`contractEvidence` 使用服务日期半开区间，避免跨月工单被重复或漏算。未解决：评价暂无追评或申诉入口（首版按需求仅一次）。
- 报告素材：第 5 章 m3_rating 主键与 m3_fulfillment_record 推导实耗的说明；第 6 章可画结算读取上下文 DFD（外部实体：M4/结算；处理：读取履约证据；数据存储：m3_work_order、m3_fulfillment_record、m3_exception、m3_rating）；第 8 章「按发生标识只读暴露、不跨模块查表」的架构取舍；第 9 章老人评价与事件时间线操作（截图待补）。事实句：每张工单只能评价一次且保留首次结果，重复评价返回 13008；两种来源的工单完成正常履约后对外返回同结构证据，月度归属以约定服务日期落入 [from, to) 为准。