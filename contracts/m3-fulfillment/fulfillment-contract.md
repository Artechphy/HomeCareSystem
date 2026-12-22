# M3 统一工单与双方履约对外契约（v1.0）

> **维护分支**：`feat/m3-fulfillment`（成员三）
> **状态**：v1.0 实现版，已对齐 [shared-contract.md](../shared/shared-contract.md)、[ADR-001](../../docs/adr/ADR-001-tech-stack.md)、[ADR-002](../../docs/adr/ADR-002-settlement-ownership.md)、[ADR-004](../../docs/adr/ADR-004-checkin-verification.md) 与 [M3 详细设计](../../archive/docs/baseline/development-design/m3-fulfillment/00-START-HERE.md)
> **消费者**：M2（派单与时间窗口，负责来源 `RESERVATION`）、M4（长期合同，负责来源 `CONTRACT`），以及结算读取方

---

## 1. 模块职责与边界

- **做什么**：把 M2 临时预约指派与 M4 合同周期发生项统一为同一张工单（`WorkOrder`），承载老人签发服务码、劳务核码签到/签退、老人确认/评价、异常登记与平台裁决，以及只读履约凭证查询。
- **不做什么**：不挑选劳务、不计算工资、不做时间锁判定（只调用 `TimeResourceFacade.holds` 复核）。平台不代替老人确认，不补造缺失的签到/签退时刻。
- **所有权**：`/api/m3/*`、`m3_*` 六张表、错误码 `13000–13999`、报告图前缀 `m3_fig_`。

---

## 2. 跨模块 Java 门面（供 M2 / M4 进程内调用）

接口源码位于 `backend/modules/m3_fulfillment/src/main/java/com/homecare/core/contract/visit/`（与 M2 分支 `core/contract/visit` 同名同内容，合并时去重保留一份，见该目录 `PACKAGE-NOTE.txt`）。

### 2.1 `WorkOrderFacade`（由 `OrderCommandService` 实现）

```java
Order create(Visit visit);                      // 默认方法，委托 createAll
List<Order> createAll(List<Visit> visits);      // 批量建单，与调用方共用同一事务
Optional<Order> find(Key key);                  // 按 (sourceType, visitId) 查
Optional<Order> byOrderId(String orderId);
void cancel(Key key, String reason);            // 来源方撤销：仅 PENDING_VISIT -> CANCELLED
```

`Visit` 结构：`Key(sourceType, visitId)`、`sourceId`（预约号/合同号）、`planId`（合同来源必填）、`elderId`、`workerId`、`Window(serviceDate, startTime, endTime)`、`List<Item(serviceId, minutes)>`（分钟合计须等于窗口长度）。

建单规则：

| 规则 | 行为 |
|---|---|
| 幂等键 | `sourceType + ":" + visitId`，唯一索引兜底；重放时比较规范载荷 SHA-256 摘要，一致返回原单，不一致抛 `13009` |
| 来源核对 | 调 `ReservationFacade.assignment(visitId)` 或 `ContractFacade.occurrence(visitId)`，查无或与传入 `Visit` 不等价 → `13005` |
| 锁核对 | `TimeResourceFacade.holds(visit)` 必须为 `true`，否则 `13005` |
| 参与者与快照 | `M1PlatformFacade` 校验老人/劳务角色、服务存在、劳务技能覆盖；写入服务名称快照 |
| 重复有效单 | 同一预约（`RESERVATION`）已存在另一张未取消工单 → `13009` |
| 写入内容 | 工单 + 服务快照 + 空履约凭证行 + 首条审计事件（`SYSTEM`，`建单`），同事务提交；批次内任一失败整批回滚 |
| 取消 | 仅 `PENDING_VISIT` 可取消；已取消重放返回成功；其他状态 → `13007` |

### 2.2 `FulfillmentFacade`（由 `FulfillmentQueryService` 实现）

```java
Optional<Evidence> evidence(Key key);                                       // 单工单完整证据
List<Evidence> contractEvidence(String contractId, LocalDate from, LocalDate to); // 按服务日期 [from, to) 取合同证据
History history(String elderId, String workerId);                           // 评价均值/次数、共同完单数
```

- `Evidence`：`Order` + `checkinAt` + `checkoutAt` + `confirmedAt`（缺失为 `null`）+ 该单全部异常类别 `exceptionKinds` + `rating`。
- `contractEvidence` 按 `service_date` 落在 `[from, to)` 归属月份，缺凭证的日期由 M4 对照计划识别，不按正常完成处理。
- `history` 只统计 `COMPLETED` 的共同完单；评分均值按该劳务全部有效评分，无评分时 `reviews=0, averageStars=0.0`。

### 2.3 上游依赖兜底（`M3UpstreamAutoConfiguration`）

M2/M4 未装配时，模块通过自动配置注册 fail-closed 兜底 Bean（`@ConditionalOnMissingBean`，真实 Bean 出现后自动让位）：

- `ReservationFacade` / `ContractFacade` 返回空 → 来源校验一律 `13005`；
- `TimeResourceFacade.holds` 恒 `false`、`check` 恒报冲突 → 建单一律 `13005`；
- 查询接口与种子工单仍可正常演示，不伪造建单成功。

---

## 3. HTTP 接口（`/api/m3/*`）

统一 `ApiResponse<T>` 信封与分页 `PageResult<T>{items,total,page,pageSize}`（默认 `page=1,pageSize=20`，最大 100）。除 `@RequireAuth` 接口外，写操作均校验 `@RequireActiveUser` 与对应权限码。

| 方法与路径 | 角色 / 权限 | 用途 | 请求体 | data |
|---|---|---|---|---|
| `GET /api/m3/orders` | 全部已登录（老人仅本人、劳务仅本人、管理员全量） | 工单列表，可按 `status`、`serviceDate`、`sourceType` 过滤 | — | `PageResult<Visit>` |
| `GET /api/m3/orders/{orderId}` | 参与双方或管理员（否则 `13002`） | 工单详情 | — | `Visit` |
| `GET /api/m3/orders/{orderId}/record` | 同上 | 履约凭证 | — | `Record` |
| `GET /api/m3/orders/{orderId}/events` | 同上 | 状态审计（仅追加，按时间升序） | — | `Audit[]` |
| `POST /api/m3/orders/{orderId}/code` | `ELDER` + `m3:workorder:confirm` | 签发或刷新 6 位服务码（刷新即废旧码） | — | `Pass{code,expiresAt}` |
| `POST /api/m3/orders/{orderId}/check-in` | `WORKER` + `m3:workorder:checkin` | 核码签到 | `{code:"6位数字"}` | `Visit` |
| `POST /api/m3/orders/{orderId}/check-out` | `WORKER` + `m3:workorder:checkin` | 提交服务说明并签退 | `{summary}`（≤2000，非空） | `Visit` |
| `POST /api/m3/orders/{orderId}/confirm` | `ELDER` + `m3:workorder:confirm` | 确认完成 | — | `Visit` |
| `POST /api/m3/orders/{orderId}/rating` | `ELDER` + `m3:workorder:confirm` | 完成后评价一次 | `{rating:1..5, comment?}` | `Record` |
| `POST /api/m3/orders/{orderId}/exceptions` | `ELDER`/`WORKER`/`ADMIN` 且为参与方（管理员任意） | 登记异常事实 | `{kind, reason}`（≤1000） | `Case` |
| `GET /api/m3/exceptions` | 全部已登录（老人/劳务仅本人相关工单，管理员全量） | 异常查询，可按 `orderId` 过滤 | — | `PageResult<Case>` |
| `POST /api/m3/exceptions/{caseId}/resolve` | `ADMIN` + `m3:exception:resolve` | 异常裁决 | `{decision, note}`（≤1000） | `Case` |

### 3.1 视图字段

- **Visit**：`orderId, sourceType(RESERVATION|CONTRACT), sourceId, visitId, planId?, status, items[{serviceId, minutes, serviceName}], elderId, workerId, serviceDate(YYYY-MM-DD), startTime(HH:mm), endTime(HH:mm)`。
- **Record**：`recordId, orderId, checkinAt?, checkoutAt?, actualMinutes?, summary?, confirmedAt?, rating?, comment?`（未发生的环节省略字段）。
- **Audit**：`fromStatus?, toStatus, actorId, reason, createdAt`（首条建单事件无 `fromStatus`）。
- **Pass**：`code`（6 位数字明文，仅本次响应出现，不落库明文、不进日志、不进列表）、`expiresAt`。
- **Case**：`caseId, orderId, kind, reason, reportedBy, createdAt, decision?, reviewerId?, reviewNote?, reviewedAt?`。
- 枚举：`status ∈ PENDING_VISIT | IN_SERVICE | PENDING_CONFIRM | EXCEPTION | COMPLETED | CANCELLED | TERMINATED`；`kind ∈ LATE | ABSENT | MISSED | OVERTIME | INCOMPLETE | DISPUTE`；`decision ∈ TO_CONFIRM | TERMINATE`。时间戳为 ISO-8601 带偏移（+08:00）。

### 3.2 业务规则摘要

| 环节 | 规则 |
|---|---|
| 服务码 | 仅在 `PENDING_VISIT` 且本人老人可取码；取码窗口 `[开始-15分钟, 结束)`；码 10 分钟有效且不晚于窗口结束；HMAC-SHA256 摘要存库（密钥 `HOMECARE_M3_CODE_SECRET`，未配置时进程内随机，重启旧码失效）；错误 5 次当前码失效；失败计数独立事务提交，不随错误响应回滚；下发/日志/列表不回显正确值 |
| 签到 | 本人指派的劳务；状态 `PENDING_VISIT`；时间在 `[开始, 结束)`；核码成功进入 `IN_SERVICE`，写签到时刻 |
| 签退 | 状态 `IN_SERVICE`；`now >= 约定结束`；`summary` 去空白非空；实际分钟 = `floor(实际秒数 / 60)`；按分钟比较：早于开始（不可能）或晚于结束即写一条 `m3_exception` 事实（超时优先 `OVERTIME`，`reason` 列出迟到/超时两项偏差）并转 `EXCEPTION`；无偏差转 `PENDING_CONFIRM` |
| 确认 | 本人老人；`PENDING_CONFIRM` 且已有签退凭证；转 `COMPLETED` 并写 `confirmedAt` |
| 评价 | `COMPLETED` 后本人老人一次；重复 → `13008`，保留首次结果 |
| 异常登记 | 同一工单最多一条未决异常；登记后转 `EXCEPTION`；异常期间禁止普通签到/签退 |
| 缺勤扫描 | `M3AbsentSweepJob` 扫过期未签到的 `PENDING_VISIT` 登记 `ABSENT`；默认关闭，`homecare.m3.scheduler-enabled=true` 启用，周期 `homecare.m3.absent-sweep-ms`（默认 60000） |
| 裁决 | `TO_CONFIRM` 需完整签到、签退、实耗与说明，否则 `13007`；`TERMINATE` 保留已有记录、不补造时长；裁决写入审计 |

### 3.3 M3 专属错误码（`13000–13999`）

| 错误码 | HTTP | 含义 | 客户端动作 |
|---|---|---|---|
| `13001` | 404 | 工单或异常单不存在 | 刷新 |
| `13002` | 403 | 非参与方或未指派 | 移除详情 |
| `13003` | 409 | 重复签到或签退 | 刷新原状态 |
| `13004` | 400 | 服务码无效、过期或失败超限 | 请老人重新取码 |
| `13005` | 409 | 来源、内容、技能或时间锁不符 | 回滚并通知来源模块 |
| `13006` | 409 | 不在允许时间（取码/签到/签退时间窗） | 展示允许时间 |
| `13007` | 409 | 非法状态跳转、未决异常或凭证不完整 | 刷新状态 |
| `13008` | 409 | 重复评价 | 保留首次结果 |
| `13009` | 409 | 幂等载荷冲突或重复有效单 | 停止重试并核对发生项 |

---

## 4. 状态机

```text
[*] --> PENDING_VISIT
PENDING_VISIT --> IN_SERVICE      : 劳务核码签到
PENDING_VISIT --> CANCELLED       : 来源方撤销（WorkOrderFacade.cancel）
PENDING_VISIT --> EXCEPTION       : 缺勤扫描 ABSENT / 主动登记异常
IN_SERVICE    --> PENDING_CONFIRM : 正常签退（无偏差）
IN_SERVICE    --> EXCEPTION       : 偏差签退（LATE/OVERTIME）或登记异常
PENDING_CONFIRM --> COMPLETED     : 老人确认
PENDING_CONFIRM --> EXCEPTION     : 老人异议 / 其他方登记异常
EXCEPTION     --> PENDING_CONFIRM : 平台裁决 TO_CONFIRM（凭证完整）
EXCEPTION     --> TERMINATED      : 平台裁决 TERMINATE
COMPLETED     --> COMPLETED       : 老人一次评价（状态不变）
```

其余迁移一律 `13007`（或按前置状态返回 `13003/13006`）。`CANCELLED`、`TERMINATED` 只读；取消重放幂等成功。所有状态迁移写入 `m3_transition`，操作者仅为 `SYSTEM` 或当前真实登录用户。

---

## 5. 数据表（`database/m3_fulfillment/`）

| 表 | 职责 | 关键约束 |
|---|---|---|
| `m3_work_order` | 统一工单与来源快照、状态、服务码摘要 | `idempotency_key` 唯一、`(source_type, visit_id)` 唯一、同一预约仅一张未取消工单（部分唯一索引）、服务码仅 `PENDING_VISIT` 可存在 |
| `m3_work_order_service` | 上门内容快照（名称 + 分钟） | PK `(order_id, service_id)`，分钟 1–1439 |
| `m3_fulfillment_record` | 履约凭证，建单初始化为空行 | 每单唯一；实耗由签到签退推导；确认时间晚于签退 |
| `m3_transition` | 状态审计，仅追加 | 状态枚举约束 |
| `m3_exception` | 异常事实与审核轨迹 | 同单最多一条未决异常（部分唯一索引）；裁决四字段同空或同非空 |
| `m3_rating` | 完成后每单一次评价 | PK `order_id`，评分 1–5 |

脚本：`01_schema.sql`（建表）、`02_seed.sql`（5 工单/10 服务/5 凭证/8 审计/1 评价）、`03_verify_constraints.sql`（事务内回滚自检）、`README.md`。与 `contracts/shared/development-kit/database/m3_fulfillment/` 评审稿一致。

---

## 6. 配置项与装配

| 配置 | 默认 | 说明 |
|---|---|---|
| `HOMECARE_M3_CODE_SECRET` / `homecare.m3.code-secret` | 空（进程内随机并 WARN） | 服务码 HMAC 密钥，联调/生产至少 16 字节 |
| `homecare.m3.scheduler-enabled` | `false` | 是否启用缺勤扫描定时任务 |
| `homecare.m3.absent-sweep-ms` / `absent-sweep-initial-ms` | `60000` | 扫描周期 / 首次延迟（毫秒） |

- 模块描述：`com.homecare.m3.M3ModuleDescriptor`（`@Component`），`/api/common/modules` 可见 `m3_fulfillment` 为 `LIVE`。
- 自动配置：`resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册 `M3UpstreamAutoConfiguration`。
- SQL 不在应用启动时自动执行，需按 `database/m3_fulfillment/` 顺序导入。

---

## 7. 前端插件

- 路径：`frontend/modules/m3_fulfillment/{plugin.tsx, FulfillmentView.tsx, m3Api.ts}`；`plugin.tsx` 默认导出 `ModulePlugin`，`id='m3_fulfillment'`、`mode='LIVE'`，壳工程通过 `import.meta.glob` 自动替换内置 `MOCK_ADAPTER`，未改动 `frontend/shell/`。
- 路由：`m3-fulfillment-view`（`allowedRoles: ELDER/WORKER/ADMIN`，`portal: 'SHARED'`，`order: 30`），按当前登录角色在同一页面切换三端工作面：
  - 老人端：待上门签发/刷新服务码（6 位大字 + 倒计时）、待确认核对凭证并确认完成、完成后 1–5 星评价一次、登记异议/异常、异常处理中与历史流水；
  - 劳务端：待上门输入 6 位码签到、服务中到达约定结束时间后填写说明签退、登记异常、历史记录；
  - 管理端：KPI 概览、异常队列与裁决弹窗（凭证完整才可选「退回待确认」）、全量工单按状态/日期/来源筛选、详情含履约凭证与仅追加事件时间线。
- 数据请求：`@shell/api/client` 的 `apiRequest`，相对路径 `/api/m3/*`（Vite 代理至 `http://127.0.0.1:8080`）；失败时保留重试并展示业务码与 traceId，不用本地成功替代。

---

## 8. 验证与证据

- 后端集成测试：`backend/modules/m3_fulfillment/src/test/java/com/homecare/m3/M3FulfillmentIntegrationTest.java`，11 个用例 `t01–t11` 对应 M3-T01～T11，使用真实 PostgreSQL 16 隔离 schema（同时导入 M1+M3 脚本）、内存替身 `ReservationFacade/ContractFacade/TimeResourceFacade` 与 `@Primary MutableClock`。
- 运行方式：设置 `PG_HOST/PG_PORT/PG_USER/PG_PASSWORD/PG_DATABASE` 后执行 `mvn -f backend/core/pom.xml test -Dtest=M3FulfillmentIntegrationTest`；全量 `mvn -f backend/core/pom.xml test` 还会跑 M1 测试与带 M3 兜底自动配置的 `M1OfflineWiringTest`。
- 前端：`frontend/shell` 下 `vite build` 通过；TypeScript 严格检查通过。
- 过程记录：`docs/report/m3-fulfillment/worklog/20261221-M3-01..04/record.md`。
- **未验证**：真实登录后的浏览器端到端点按（M2/M4 合入前仅单测层面替身验证）、与 M2/M4 真实 Bean 的联调、缺勤扫描定时任务在长时运行下的调度验证。

---

## 9. 合并与待对齐事项

1. `com.homecare.core.contract.visit` 包当前暂放在 M3 模块源码树内（`PACKAGE-NOTE.txt` 已说明）：`develop` 尚未包含该包，M2 分支 `core/contract/visit` 有同名文件。合入 `develop` 时由契约对齐流程保留一份到 `backend/core`，删除模块内副本；M3 实现仅依赖接口签名，无需改业务代码。
2. `M3Configuration` 标注 `@EnableScheduling`，是缺勤扫描的调度基础；如平台希望统一调度配置，可在对齐时迁至 core。
3. 服务码密钥、缺勤扫描开关与周期需写入部署说明。
4. 前端 `badgeCount` 沿用壳工程 Mock 数据口径（角标仅作提示），页面真实数据以 `/api/m3` 为准。