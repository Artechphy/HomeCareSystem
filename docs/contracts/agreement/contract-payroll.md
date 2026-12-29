# M4 长期合同与周期薪资对外契约（v1.0）

对应模块 `backend/modules/m4_contract`（包 `com.homecare.m4`）、前端 `frontend/modules/m4_contract`、SQL `backend/src/main/resources/db/agreement`。分支 `feat/m4-contract`，表前缀 `m4_`，接口前缀 `/api/m4`，错误码段 `14000–14999`，报告图前缀 `m4_fig_`。

## 1. 模块职责与边界

- **M4 维护**：合同、不可变条款版本、双方表决（`m4_change` / `m4_confirmation`）、周期发生项 `m4_occurrence`、按自然月的固定薪资账单与复核台账（`m4_period_settlement` / `m4_adjustment`）。
- **M4 不直接维护**：时间资源占用（M2 的 `m2_time_window_slot`）、统一工单与履约凭证（M3 的 `m3_work_order` / `m3_fulfillment_record`）。所有跨模块写操作只经 Java 门面。
- **对外提供**：`ContractFacade`（真实实现 `M4ContractFacade`）与 `SettlementQueryProvider`（`type = CONTRACT_PERIOD`）。

## 2. 跨模块 Java 门面

### 2.1 M4 提供的 `ContractFacade`（`service/M4ContractFacade`）

| 方法 | 语义 |
| --- | --- |
| `occurrence(visitId)` | 仅当发生项存在且状态为 `SCHEDULED` 时返回由合同、条款版本与发生日还原的 `Visit`（`Source.CONTRACT`、`sourceId=contractId`、`planId`、双方、`Window(serviceDate, startTime, endTime)`、按 `serviceId` 排序的 `items`），与 M4 调用 `WorkOrderFacade.createAll` 时的入参完全一致；否则返回空。M3 建单时用它核对来源契约。 |
| `contract(contractId)` | 返回 `ContractSummary(contractId, elderId, workerId, status, startDate, endDate)`；合同不存在返回空。 |

### 2.2 M4 消费的上游门面

| 门面 | 使用点 | 说明 |
| --- | --- | --- |
| `M1PlatformFacade` | 条款校验、预览/发起签约 | `findUserById`、`findServiceById`、`listActiveServices`、`listWorkerSkillIds`；校验服务存在且启用、劳务具备全部分钟项目技能；发起人/对方角色与在职状态。 |
| `TimeResourceFacade` | 预览、签约/改约/恢复/暂停/解除落地、请假 | `check(visits)` 返回非空视为冲突；`lockAll(visits)` 占用老人与劳务双方窗口；`holds(visit)` 复核；`release(key)` 释放后该幂等键不可复活。 |
| `WorkOrderFacade` | 签约/改约/恢复建单、暂停/请假/解除/改约取消 | `createAll(visits)` 返回与入参同序的 `Order(orderId, visit, status)`，幂等键固定 `CONTRACT:<visitId>`，同键不同载荷按 M3 约定返回 `13009`；`cancel(key, reason)` 仅允许 `PENDING_VISIT → CANCELLED`。 |
| `FulfillmentFacade` | 月末核算、每日维护 | `evidence(Key)` 对照签到/签退/确认时间/异常类别/工单状态；`contractEvidence(contractId, [from, to))` 供扩展核对（当前核算按发生项逐个取 `evidence`）。 |

### 2.3 结算查询提供方

`config/M4Configuration` 注册 `SettlementQueryProvider`：`type() = CONTRACT_PERIOD`；`visibleTo(principal)` 对 ADMIN 返回全部周期账单，对 ELDER / WORKER 仅返回 `elder_id = userId OR worker_id = userId` 的账单；记录字段为 `SettlementRecordDto(settlementId, CONTRACT_PERIOD, contractId=refId, elderId, workerId, periodLabel, amount, SettlementStatus, createdAt)`。M2 的 `m2SettlementQuery` 为 `ONCE_ORDER`，由调用方按 `type()` 区分（M4 注入 `List<SettlementQueryProvider>` 时须按 `type()` 选择）。

## 3. HTTP 接口（`/api/m4/*`）

统一响应包 `ApiResponse{code, message, data, timestamp, traceId}`；`M4ExceptionHandler` 仅处理 `M4Controller` 抛出的 `M4Exception`，按 `M4Error` 的 HTTP 状态与业务码输出；未预期异常由全局兜底返回 `10500`。

| 方法与路径 | 角色 / 权限 | 请求 | 响应 `data` |
| --- | --- | --- | --- |
| `POST /contracts/preview` | ELDER / WORKER；`@RequireActiveUser` + `m4:contract:confirm` | `ProposalInput{counterpartyId, requestId, startDate, endDate, terms, renewedFrom?}` | `Schedule{items: Window[], skippedMonths: string[], conflicts: Collision[]}`；不落库 |
| `POST /contracts` | 同上 | 同上 | `Contract`（新建时为 `PENDING_CONFIRM`，`pendingChangeId` 指向首条 `SIGN` 请求）；按 `(initiator_id, request_id)` 幂等重放 |
| `GET /contracts?status&page&pageSize` | ELDER / WORKER / ADMIN | 分页默认 1 / 20，最大 100 | `PageResult<Contract>`（ELDER 仅本人为老人、WORKER 仅本人为劳务、ADMIN 全部；`created_at DESC, contract_id DESC`） |
| `GET /contracts/{contractId}` | 三角色，校验归属 | — | `Contract`；非参与方 403 / `10003`，不存在 404 / `14001` |
| `GET /contracts/{contractId}/occurrences?serviceDate&page&pageSize` | 三角色，校验归属 | 可选日期过滤 | `PageResult<Occurrence{visitId, planId, serviceDate, status, orderId?}>` |
| `GET /contracts/{contractId}/changes` | 三角色，校验归属 | — | `Change[]`（含全部历史与普通参与方表决，过滤 `SYSTEM` 落地标记） |
| `POST /contracts/{contractId}/changes` | ELDER / WORKER（合同一方）；active + `m4:contract:confirm` | `AmendInput{kind: AMEND\|PAUSE\|RESUME\|LEAVE\|TERMINATE, effectiveDate, reason, terms?}` | `Change`（`PENDING`，发起人已投同意票） |
| `GET /changes/{changeId}/preview` | ELDER / WORKER；`m4:contract:confirm`（无需 active） | — | `Schedule`：`SIGN` 为生效后全期；`AMEND`/`RESUME` 为新增/保留窗口；`PAUSE`/`TERMINATE`/`LEAVE` 为将取消的窗口；`conflicts` 列出与既有占用冲突的日期 |
| `POST /changes/{changeId}/decision` | ELDER / WORKER（合同一方）；active + `m4:contract:confirm` | `{approved: boolean}` | `Contract`（最新视图）；同决定重放返回既有结果，反向决定 `14002`，非参与方 403 且不写票 |
| `GET /settlements?status&contractId&page&pageSize` | 三角色 | 分页 | `PageResult<Payroll{bill, periodStart, periodEnd, baseAmount, differences[], adjustments[]}>`（按身份过滤） |
| `POST /contracts/{contractId}/close-month` | ADMIN；active | `{periodStart: "YYYY-MM-01"}` | `Payroll`；非 `PENDING` 账单只读返回 |
| `POST /settlements/{settlementId}/review` | ADMIN；active | `{amount, reason}` | `Payroll`；仅 `PENDING` 且只允许一次最终复核 |

### 3.1 视图字段

- `ContractView`: `contractId, status, startDate, endDate, planId`（当前展示版本）, `versionNo, terms, pendingChangeId?（仅存在 PENDING 表决时）, elderId, workerId`。`status` 为**展示投影**：`ACTIVE/PAUSED` 且 `end_date < 今天` 投影为 `EXPIRED`；存在已批准、生效日已到但无 `SYSTEM` 落地标记的 `PAUSE/RESUME/TERMINATE` 时投影为对应生命周期状态。
- `TermsView`: `frequency: WEEKLY|MONTHLY, weekdays?, monthDay?, startTime, endTime, items[{serviceId, minutes}], monthlySalary`（`HH:mm`、`NON_NULL`）。
- `ChangeView`: `changeId, contractId, kind, planId, proposerId, status: PENDING|ACCEPTED|REJECTED, effectiveDate, reason, terms, votes[{actorId, approved, createdAt}]`。
- `PayrollView`: `bill{settlementId, settlementType="CONTRACT_PERIOD", refId=contractId, elderId, workerId, periodLabel="yyyy-MM 合同月薪", amount, status: PENDING|RECORDED|ADJUSTED, createdAt}, periodStart, periodEnd(次月初，不含), baseAmount, differences[{kind, serviceDate?, orderId?, reason}], adjustments[{reviewerId, oldAmount, newAmount, reason, createdAt}]`。
- 金额：`BigDecimal` 两位小数存储，JSON 去尾零（`2800.00 → 2800`）；金额字段不出现于 `bill` 之外的重复定义，`PayrollView` 同时给出约定月薪 `baseAmount` 与入账金额 `bill.amount`。

### 3.2 错误码（`14000–14999`）

| 码 | 枚举 | HTTP | 触发场景 |
| --- | --- | --- | --- |
| `14001` | `CONTRACT_NOT_FOUND` | 404 | 合同/条款版本/变更/账单不存在 |
| `14002` | `STATE_CONFLICT` | 409 | 状态不允许（非合同方表决不写票之外的重复 PENDING、待决期间重复提交、已批准未生效同类变动叠加、反向决定、旧版 `planId`、非 `PENDING` 账单复核、`IN_SERVICE/PENDING_CONFIRM/EXCEPTION` 凭证未决时复核） |
| `14003` | `SCHEDULE_CONFLICT` | 409 | 签约/改约/恢复时时间资源冲突或发生项唯一键冲突；`data = {conflicts: [{serviceDate, reason}]}`，整批事务回滚，原因只给通用描述不泄露其他合同参与方 |
| `14004` | `INVALID_TERMS` | 400 | 条款/日期/周期/金额非法、零次上门、续约起日不晚于原合同止日、账单月份非法或不在合同期 |
| `14005` | `PAYROLL_CONFLICT` | 409 | 薪资周期未结束即核算或复核、账单已非 `PENDING` 再次复核 |

`14003` 的 `data` 结构：`{"conflicts":[{"serviceDate":"2027-03-29","reason":"时间资源冲突"}]}`；`SIGN/AMEND/RESUME` 在同事务内依次展开发生项、`lockAll`、`createAll`、回填 `orderId`、激活版本；任一步失败整体回滚并保留原版本与原工单。

## 4. 状态与业务规则摘要

- **签约**：发起（`PENDING_CONFIRM` + `SIGN` PENDING + v1 `PROPOSED`）→ 对方同意（双方各一票为 `true`）→ 单事务展开 `[startDate, endDate]`（两端含）按周/月规则生成发生项 → `TimeResourceFacade.lockAll` → `WorkOrderFacade.createAll` → 回填 `orderId` → 版本 `EFFECTIVE`、合同 `ACTIVE`、请求 `ACCEPTED`、写 `SYSTEM` 落地标记。首日不得早于发起当日零点、已开始日期拒绝、零次展开拒绝（14004）。拒绝：`SIGN` 拒绝时合同与 v1 均为 `REJECTED`。
- **周期展开**：`WEEKLY` ISO 周一=1…周日=7；`MONTHLY` 1–31 日，短月缺失整月跳过并记入 `skippedMonths`（形如 `2027-02`），不挪月末；版本生效区间 `[effectiveFrom, effectiveTo)`；窗口整分钟且 `start < end`；服务分钟合计等于窗口时长。
- **变更**：`AMEND` 提议即创建 v(max+1) `PROPOSED` 版本（`effectiveFrom=effectiveDate, effectiveTo=endDate+1`），仅 `ACTIVE` 可提；`PAUSE/TERMINATE` 在 `ACTIVE`（`TERMINATE` 还可在 `PAUSED`）；`RESUME` 仅 `PAUSED`，复制暂停前版本为新 `PROPOSED`；`LEAVE` 仅 `ACTIVE` 且生效日当天存在未开始的 `SCHEDULED` 发生项。`effectiveDate` 不早于今天、不晚于合同止日；`AMEND` 必须带 `terms`，其余不得带 `terms`；每个合同同时只允许一条 `PENDING`。
- **变更生效**：`LEAVE` 立即取消当日工单、释放占用、发生项 `CANCELLED`；`PAUSE/TERMINATE/RESUME` 若 `effectiveDate > 今天` 则仅置请求 `ACCEPTED`，由每日维护在到期日落地（`PAUSE` 取消生效日起未开始安排、缩短当前版本、合同 `PAUSED`；`RESUME` 排除已批准 `LEAVE` 日期与仍 live 日期后重排并激活新版本；`TERMINATE` 取消未开始安排、缩短所有仍覆盖生效日的版本、合同 `TERMINATED`）。`AMEND` 立即生效：取消受影响未开始工单并释放、旧版本按生效日缩短或 `SUPERSEDED`、新版本跳过仍 live 日期后重排。
- **续约**：`renewedFrom` 指向原合同，须同双方且 `startDate > 原 endDate`；另建新合同并保留原合同。
- **到期**：每日维护 `UPDATE … SET status='EXPIRED' WHERE status IN ('ACTIVE','PAUSED') AND end_date < today`，不覆盖 `TERMINATED`。
- **月末核算 `close-month`**：按自然月 `[月初, 次月初)` 一条账单。`baseAmount` 取月初生效版本月薪，否则取月内最早生效版本，否则回退到月前最近版本，无任何适用版本返回 14004。仅 `ACTIVE/PAUSED/TERMINATED/EXPIRED` 且月份与合同期有交集可核算；周期未结束 14005；`periodStart` 非 1 日或不在合同期 14004；已非 `PENDING` 重算只读返回。
  - 差异 `Delta.kind`：`PARTIAL_MONTH`（起日>月初或止日<月末）、`TERMS_CHANGED`（月内 versionNo>1 的新版本或同月出现多月薪）、`PAUSE/RESUME/LEAVE/TERMINATION`（对照已接受变动 `effective_date ∈ [月初, 次月初)`）、以及逐个非取消发生项对照 M3 凭证：`EVIDENCE_MISSING`、`ABSENT`（`PENDING_VISIT`）、`UNSETTLED`（`IN_SERVICE`/`PENDING_CONFIRM`/`COMPLETED` 无确认时间）、`EXCEPTION`、`TERMINATED`、`ORDER_CANCELLED`，整月无有效发生项记 `NO_OCCURRENCE`。无差异 `RECORDED`，有差异保持 `PENDING`；`amount` 始终等于 `baseAmount`，不自动扣减。
- **复核 `review`**：仅 ADMIN、仅 `PENDING`、周期已结束、期间不存在 `IN_SERVICE/PENDING_CONFIRM/EXCEPTION` 凭证；同事务写 `m4_adjustment`（前后金额、理由、复核人）；金额等于原额记 `RECORDED`，否则 `ADJUSTED`；只允许一次。
- **每日维护**（`MaintenanceService.runDaily`，`M4MaintenanceJob` 默认关闭，`homecare.m4.scheduler-enabled=true` 开启，cron `homecare.m4.daily-cron` 默认 `0 0 0 * * *` Asia/Shanghai）：落地到期生命周期变动 → 到期合同标 `EXPIRED` → 已建单发生项按 M3 证据标 `FINISHED` → 为存活合同生成当月 `PENDING` 计划账单；每月 1 日补算上月（无差异自动 `RECORDED`）。

## 5. 数据表与约束

`schema` 位于 `backend/src/main/resources/db/agreement/01_schema.sql`，种子 `02_seed.sql`，约束自检 `03_verify_constraints.sql`。表与职责见 [backend/src/main/resources/db/agreement/README.md](../../../backend/src/main/resources/db/agreement/README.md) 与 [03-data-model.md](../../../archive/design/baseline/development-design/m4-contract/03-data-model.md)。要点：

- `m4_service_contract`：`(initiator_id, request_id)` 唯一保证提案幂等；`(elder_id, worker_id)` 互斥约束（不同用户）。
- `m4_recurring_plan`：EFFECTIVE 版本同合同生效区间由 `btree_gist` 排他约束保证不重叠；`weekdays` 与 `month_day` 互斥检查；所有发生项经 `(contract_id, plan_id)` 复合外键归属条款版本。
- `m4_change`：`uk_m4_pending` 部分唯一索引 `WHERE status='PENDING'` 保证每合同同时仅一条待决。
- `m4_confirmation`：主键 `(change_id, actor_id)`，只插入不更新；`actor_id='SYSTEM'` 为落地标记，对 HTTP 视图过滤。
- `m4_occurrence`：`(plan_id, service_date)` 唯一；部分唯一索引 `uk_m4_live_day` 保证同合同同日最多一条非 `CANCELLED` 发生项；`order_id` 唯一。
- `m4_period_settlement`：`(contract_id, period_start)` 唯一；检查约束要求 `period_start` 月初、`period_end` 次月初、非 `ADJUSTED` 时 `amount = base_amount`，禁止未复核自动扣减。
- `m4_adjustment`：理由非空，记录 `old_amount / new_amount / reviewer_id / reason`。

## 6. 配置、装配与运行

- 后端：`M4ModuleDescriptor`（`ModuleDescriptor`，id `m4_contract`）注册到 `/api/common/modules`；`M4Configuration` 提供 `SettlementQueryProvider`；`M4MaintenanceJob` 仅在 `homecare.m4.scheduler-enabled=true` 时创建。
- 依赖的 Clock 注入：M4 所有需要当前时间的 Bean 构造参数统一命名为 `clock`；生产由 M3 配置的 `Clock.system(Asia/Shanghai)` 提供，测试以 `@Primary Clock` 替换。
- 运行前置：PostgreSQL 16（需允许安装 `btree_gist`）；`application.yml` 数据源默认 `jdbc:postgresql://127.0.0.1:5432/home_care`（`home_care/home_care`），需已导入 M1–M4 建表与种子脚本（本地联调用 `public` 模式）。
- 前端：`frontend/modules/m4_contract/plugin.tsx` 默认导出 `ModulePlugin{id:'m4_contract', mode:'LIVE', routes:[{id:'m4-contract-view', allowedRoles:['ELDER','WORKER','ADMIN'], portal:'SHARED', order:40}]}`，由壳的 `import.meta.glob` 自动发现并替换内置 `MOCK_ADAPTER`；API 封装见 `m4Api.ts`，页面组件 `M4ContractView` / `ContractDetail` / `TermsEditor` / `ConsentCard` / `ChangeEditor` / `PayrollList` / `PayrollReview` / `ScheduleSummary`。

## 7. 验证与证据

- 后端：`ScheduleExpanderTest`、`TermsValidatorTest` 共 16 例单测；`M4ContractIntegrationTest` 11 例（M4-T01–T11）在真实 PostgreSQL 16.10 隔离 schema 中导入 M1+M2+M3+M4 脚本并加载真实 M1/M2/M3 Bean，经 MockMvc 走完整 HTTP，全绿。日志见 `archive/reports/modules/m4-contract/evidence/mvn-m4-tests.txt`，首次失败与修复见 `mvn-integration-attempt1-failures.txt`。
- 前端：`tsc --noEmit`（含 m4 模块严格检查）与 `vite build` 通过，见 `evidence/frontend-build.txt`。
- 真实联调：Spring Boot 3 + PG16 + Vite 6 + Edge 无头浏览器完成老人发起（月 30 日跨 2 月，跳过 2027-02）→ 劳务二次确认签约（生成 2 条发生项、2 张 M3 工单、4 条 M2 占用）→ 管理员只读与周期薪资视图 → `close-month` 14005 冲突提示 → 复核弹窗。脚本记录与截图见 `evidence/browser-e2e.txt`、`evidence/browser-e2e-db-state.txt`、`evidence/screenshots/m4_fig_*.png`，摘要见工作记录 `archive/reports/modules/m4-contract/worklog/20261222-M4-ALL/record.md`。

## 8. 合并与待对齐事项

- M1 的 `GET /api/m1/users` 仅 ADMIN 可读，因此老人/劳务端发起签约时的「合同对方」下拉使用壳内演示用户表（`ctx.db.users` 按相反角色与 `ACTIVE` 过滤）；若后续开放非管理员用户目录读取，可替换为后端列表。
- `SettlementQueryProvider` 的跨模块聚合（M2 `ONCE_ORDER` + M4 `CONTRACT_PERIOD`）由上游汇总方注入 `List<SettlementQueryProvider>` 并按 `type()` 区分；M4 未改动 M2/M3/M1 代码。
- 事件/异常细类 `Delta.reason` 目前为面向管理员的通用中文提示，未携带跨合同参与方信息；若结算看板需要结构化原因码，需在共享契约中增补枚举。
- `M4MaintenanceJob` 默认不启用，联调装配时须显式设置 `homecare.m4.scheduler-enabled=true`（或由上游调度统一触发 `MaintenanceService.runDaily()`）。
- 合并 `develop` 时若 M3 的 `ContractFacade` 兜底 Bean 或 M2 的 `m2SettlementQuery` 同名 Bean 冲突，按 `@ConditionalOnMissingBean` 与 `type()` 约定让位；本分支已提供真实 `ContractFacade` 与 `CONTRACT_PERIOD` 提供方。
