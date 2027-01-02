# 现有业务设计总表与跨章节追踪矩阵（第二轮重构基准）

> **版本与冻结声明**：本表以冻结的 Phase A 业务实现基线 `3e596bd`、四模块数据库 DDL（27 表 191 字段）、业务设计文档（`docs/business/`、`docs/flows.md`、`docs/architecture.md`、`docs/decisions/`）及实测记录为唯一依据，服务于第二轮九章项目报告重构。每条核心业务规则只维护一次，供第 1—9 章正文、模型图与附录共同引用，确保前后一致。未实现的规划能力与已知实现局限均如实标注，不因报告需要而改写系统设计。

---

## 一、现有业务设计总表（BR-01 至 BR-20）

| 规则编号 | 业务规则与含义 | 源码 / SQL 真值定位 | 适用条件与触发 | 当前状态 | 关联问题 | 关联流程 / 用例 | 关联核心表 / 逻辑处理 | 实测依据与已知限制 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **BR-01** | 三角色统一登录与实时数据库鉴权：JWT 仅识别主体，每次请求实时查库核验角色、资源归属与 `ACTIVE` 状态；管理员禁止自停用且禁止代签、代签到、代确认 | `AuthInterceptor.java`、`AuthService.java`、`m1_user`、`sys_user_credential` | 全部受保护业务操作 | **已实现（含安全边界限制）** | Q02、Q13 | BP-01 / UC-01、UC-02、UC-03 | `m1_user`、`sys_user_credential` / 1.1、1.3 | E7 权限隔离通过；**局限**：无注册开户/改密（HC-001）、登出空操作且停用账号仍可登可读（HC-009）、默认 JWT 密钥重启失效（HC-008）、前端登出背景残留旧资料（HC-019） |
| **BR-02** | 服务目录统一维护与快照冻结：上架项目定义分类、建议时长与参考时薪；下架仅阻止新约定，历史预约/合同/工单各自保留项目名称、时长与单价快照 | `ServiceController.java`、`m1_service_item`、`m2_reservation_service`、`m3_work_order_service`、`m4_contract_service` | 老人选服务、管理员上下架 | **已实现（含下架复查缺口）** | Q03、Q04 | BP-01、BP-02 / UC-04、UC-05、UC-08 | `m1_service_item`、三张快照表 / 1.3、2.2 | E1 锁价与快照通过；**局限**：下架后老人按 ID 直查、无候选重试及待签合同激活存在校验缺口（HC-011） |
| **BR-03** | 组合服务时长等于窗口与提交重核价：多项目分钟总和必须严格等于单日左闭右开 `[start, end)` 分钟窗口；预览不锁资源，提交时服务端重核单价，价格变化返回 `12006` 须老人重新确认 | `M2Controller.preview`、`QuoteService.java`、`DispatchService.reserve`、`m2_reservation` | 老人预览报价与提交临时预约 | **已实现（含过去日期缺口）** | Q04 | BP-02 / UC-08 | `m2_reservation`、`m2_reservation_service` / 2.2、2.3 | E1 验证 80m+40m=120m、¥86.67 四舍五入到分及超窗拒绝、变价拦截（CE-04）；**局限**：未校验 `serviceDate >= today` 致允许预约历史日期（HC-017） |
| **BR-04** | 能力与接单意愿分离：劳务技能表记录“能做什么”，单日可用时段记录“愿何时接受自动派单”；同劳务可用时段 GiST 防重叠，被有效任务覆盖的时段禁止撤回 | `m1_worker_skill`、`m2_availability`（`EXCLUDE USING gist`）、`AvailabilityService.java` | 劳务维护技能、发布/撤回可用时段 | **已实现** | Q05 | BP-01 / UC-06、UC-07 | `m1_worker_skill`、`m2_availability` / 1.2、2.1 | M2 领域 25 断言与 Phase 3 闭环通过；**局限**：允许发布历史日期可用段（HC-017） |
| **BR-05** | 硬过滤后确定性可解释排序：候选劳务须同时满足 `ACTIVE`、具备全部所选服务技能交集、合并相邻可用时段完整覆盖预约窗口、双方无重叠锁定、未被本预约退单；再按 `50R+30F+20L` 降序、7 日负载升序、ID 升序排序并落库理由 | `CandidateRanker.java`（L43–74）、`m2_assignment(score, reason)`、`ADR-005` | 预约预览、自动派单与退单重派 | **已实现（ADR-005 待评审）** | Q05、Q06 | BP-02 / UC-08、UC-09、UC-11 | `m1_user`、`m1_worker_skill`、`m2_availability`、`m2_time_window_slot`、`m3_rating`、`m2_assignment` / 2.2、2.3、2.4 | M2 测试与 E1 验证确定性；**局限**：权重最优性缺真实运营数据（ADR-005 为 `Proposed`）、M2 全表扫描随数据增长变慢（HC-018）、劳务档案静态 `rating`/`completed_orders` 无写入逻辑（HC-021） |
| **BR-06** | 双轨共享排他时间资源：临时预约与长期合同共用 `m2_time_window_slot`，对同一归属人（老人与劳务分别落锁）在 `status='LOCKED'` 下通过 PG16 `btree_gist` 强制左闭右开时间区间排他；先提交有效，系统不擅自平移老人窗口 | `dispatch/01_schema.sql`（`EXCLUDE USING gist`）、`TimeResourceService.java`、`ADR-003` | 临时派单、合同全期生效与重排 | **已实现（ADR-003 待评审）** | Q07、Q10 | BP-02、BP-03、BP-04 / UC-08、UC-13、UC-16 | `m2_time_window_slot` / 2.3、3.2、3.3 | E3 双向冲突与并发抢窗验证一单两锁、零 500；**局限**：无强制通勤缓冲时间（劳务需自行预留） |
| **BR-07** | 预约与指派分离、退单保留原需求重派：无候选落库 `NO_CANDIDATE` 供老人重试或取消；开工前劳务退单取消旧工单（旧码失效）、释放双锁、原指派标 `RETURNED` 并排除原人自动重派（响应不泄露接替劳务）；老人取消则终止整笔需求 | `DispatchService.java`（L182–250）、`m2_reservation`、`m2_assignment`（`uk_m2_current`、`UNIQUE(reservation_id, worker_id)`） | 无候选、老人取消、劳务开工前退单 | **已实现（存在并发死锁）** | Q08 | BP-02、BP-04 / UC-09、UC-10、UC-11 | `m2_reservation`、`m2_assignment`、`m2_time_window_slot`、`m3_work_order` / 2.3、2.4、2.5 | E4 常规退单重派、隐私隔离及签到后 `409/12007` 拦截通过；**局限**：取消预约与劳务退单并发构成 AB-BA 行锁死锁，审计 10/10 触发 500（HC-003）；高并发同 `requestId` 偶返 409（HC-024） |
| **BR-08** | 有限期长期合同双签与全期原子排程：老人或劳务提议有限期周/月周期条款与固定月薪，预览展开日期与短月跳过；另一方同意时单事务展开全部 `m4_occurrence`、调用 `M2.lockAll` 与 `M3.createAll` 全部建单；任一天冲突整笔回滚返 `14003` 与冲突日列表，不产生部分生效 | `AgreementService.java`、`ActivationService.java`、`ScheduleExpander.java`、`ADR-006` | 长期合同提议、预览与双签确认 | **已实现（ADR-006 待评审）** | Q09、Q10 | BP-03 / UC-12、UC-13、UC-14 | `m4_service_contract`、`m4_recurring_plan`、`m4_recurring_plan_weekday`、`m4_contract_service`、`m4_change`、`m4_confirmation`、`m4_occurrence` / 3.1、3.2 | E2 验证 4 次上门/8 锁/4 单；E3 验证末次冲突整笔回滚；**局限**：待签发起方停用后对方仍可激活（HC-012）、同 `requestId` 异载荷不拦截与超止日短月误报（HC-023）、发生项页面 100 条截断（HC-026） |
| **BR-09** | 长期合同分类型变更、历史保留与单次换日边界：支持单日请假（`LEAVE`，仅取消当日并跨后续 `AMEND` 保留）、未来周期改约（`AMEND`，新建不可变条款版本且 `daterange` 排他）、暂停（`PAUSE`）、恢复（`RESUME`）与解除（`TERMINATE`），均仅影响生效日后未开始安排，历史事实不可改写；**不支持独立单次换日补排** | `ActivationService.java`（L179、L219、L349、L385）、`m4_recurring_plan`（GiST `daterange`）、`m4_change`（`uk_m4_pending`） | 双方协商调整存续合同 | **已实现（含多处边界局限）** | Q11、Q12 | BP-04 / UC-15、UC-16 | `m4_recurring_plan`、`m4_change`、`m4_confirmation`、`m4_occurrence`、`m2_time_window_slot`、`m3_work_order` / 3.3 | E5 验证请假跨改约保留与暂停恢复；**局限**：无单次换日补排机制（Q11 断点）；一方停用导致解约双签死锁（HC-010）；在途争议工单阻塞当日解约（HC-013）；发起人无法撤回未表决提案（HC-010）；未来日 `RESUME` 冲突吞异常卡死（HC-023） |
| **BR-10** | 合同到期与未来生效变更每日幂等落地：每日上海业务日扫描到期合同置 `EXPIRED`（不覆盖提前解除）、落地到期已批准暂停/恢复/解除、按 M3 凭证回填已完成/终止发生项为 `FINISHED` | `MaintenanceService.java`（L54–100）、`application.yml` | 每日零点时钟触发 | **已实现（默认关闭调度）** | Q12、Q19 | BP-04、BP-07 / 内部维护 | `m4_service_contract`、`m4_change`、`m4_occurrence`、`m3_work_order` / 3.4、3.5 | 源码存在且开启调度可运行；**局限**：`application.yml` 默认关闭三模块定时任务且无管理员手动补跑入口（HC-007） |
| **BR-11** | 统一上门工单与跨轨幂等防重：临时指派（`RESERVATION:assignmentId`）与合同发生项（`CONTRACT:visitId`）互斥汇入 `m3_work_order`，以 `idempotency_key` 与规范化 JSON 数组 SHA-256 `payload_hash` 防重放，事务内反向只读核验来源与双锁 | `OrderCommandService.java`、`docs/flows.md`、`m3_work_order`（`UNIQUE(source_type, visit_id)`、`uk_m3_reservation_live`） | 临时派单建单、合同全期批量建单 | **已实现** | Q07、Q10、Q17 | BP-02、BP-03、BP-05 / UC-08、UC-13、UC-17 | `m3_work_order`、`m3_work_order_service`、`m3_transition` / 2.3、3.2 | E1/E2/E3 验证跨轨幂等建单与同载荷重放返回原单 |
| **BR-12** | 当次上门资料最小必要授权：仅允许当日 `PENDING_VISIT` 或 `IN_SERVICE` 工单的当前指派 `ACTIVE` 劳务按 `orderId` 拉取老人电话与住址，响应强制 `Cache-Control: no-store`，首页不内联明文 | `VisitContactService.java`（L43–77）、`m1_elder_profile`、`m1_user` | 劳务当日上门前查看联系资料 | **已实现（前端有局部缺口）** | Q13 | BP-05 / UC-18 | `m1_user`、`m1_elder_profile`、`m3_work_order` / 4.1 | E7 验证越权/非当日/已完工拦截与 `11009` 缺资料提示；**局限**：劳务工单详情页缺快捷入口（HC-026）、登出后前端未清背景老人住址（HC-019） |
| **BR-13** | 6 位一次性 HMAC 服务码现场核验签到：老人于 `[开始前 15 分钟, 结束)` 签发 6 位数字码（明文仅当次返回，库内存 HMAC 摘要 `code_digest`，10 分钟或窗尾失效）；劳务于 `[开始, 结束)` 核验签到，连续错 5 次立即作废，离开待上门态数据库 CHECK 强制清空摘要 | `FulfillmentService.java`（L73+）、`M3Configuration.java`、`m3_work_order`、`ADR-004` | 劳务到达现场，双方核验开工 | **已实现（ADR-004 待评审，含重启限制）** | Q14 | BP-05 / UC-19 | `m3_work_order`、`m3_fulfillment_record`、`m3_transition` / 4.2 | E1/E7 实测核码、错码拒与越权拦截；**局限**：默认随机密钥致重启后未过期码失效（HC-008）；无法防止线下口头转告服务码（已知边界取舍） |
| **BR-14** | 实际服务时间如实计算与签退宽限窗：须到达约定结束时刻方可签退（禁止提前签退），提交非空服务说明，数据库 CHECK 强制 `actual_minutes = floor((checkout - checkin)/60)`；约定结束后默认 15 分钟宽限内正常转 `PENDING_CONFIRM`，超宽限自动登记 `OVERTIME` 异常（迟到且超时主类记 `OVERTIME`） | `FulfillmentService.java`（L54–68、L173–205）、`m3_fulfillment_record`、`application.yml` | 劳务完成服务提交签退 | **Phase A 已修复宽限（提前结束仍受限）** | Q15 | BP-05、BP-06 / UC-20 | `m3_fulfillment_record`、`m3_work_order`、`m3_exception`、`m3_transition` / 4.3 | Phase A `M3FulfillmentIntegrationTest.t07` 验证 +5m 正常、+20m 超时（HC-002 修复）；**局限**：提前 1 秒即拒 `409/13006`，尚无提前结束正常记录路径 |
| **BR-15** | 老人独立完工确认与每单唯一评价：签退仅进入 `PENDING_CONFIRM`，由老人核对实绩后确认转为 `COMPLETED`，确认后可独立提交每单唯一的 1–5 星评价；确认前有质量异议则转入异常处理 | `FulfillmentService.java`、`m3_fulfillment_record(confirmed_at)`、`m3_rating` | 劳务签退后老人验收与评价 | **已实现（缺超时兜底与档案同步）** | Q16 | BP-05 / UC-21、UC-22 | `m3_work_order`、`m3_fulfillment_record`、`m3_rating` / 4.4 | E1 实测确认与 5 星评价；Phase A 修复老人端遗漏服务中工单（HC-004）；**局限**：老人停用/长期不确认缺超时兜底（HC-010）、评价后 `m1_worker_profile` 不更新（HC-021） |
| **BR-16** | 异常立案、未签到缺勤扫描与凭证前置互斥裁决：同单最多一条未决异常（`uk_m3_open_case`）；窗尾未签到由定时扫描记 `ABSENT`；管理员须填非空理由在 `TO_CONFIRM`（须具备完整原始签到/签退记录，交还老人确认，禁补造记录与代确认）与 `TERMINATE`（同事务调用 `M2.release` 释放双方时间锁）间互斥裁决 | `ExceptionService.java`（L113–160）、`m3_exception`（四字段同空/同非空 CHECK） | 双方报异议、超时/缺勤立案与平台裁决 | **Phase A 已修复终止释锁** | Q15、Q16 | BP-06 / UC-23、UC-24 | `m3_exception`、`m3_work_order`、`m3_transition`、`m2_time_window_slot` / 5.1、5.2、5.3、5.4 | E6 补验裁决闭环；Phase A `t09` 验证终止后 `remaining_LOCKED=0`（HC-006 修复）；**局限**：缺勤定时扫描默认关闭（HC-007） |
| **BR-17** | 费用按来源分表独占写入与按次结算：临时预约由 M2 独占写入 `m2_once_settlement`，正常完工按 `Σ(分钟×时薪)/60` 总额四舍五入到分记 `RECORDED`，曾有异常或终止建 `PENDING` 待人工复核；按 `order_id` 与 `assignment_id` 双唯一防重 | `OnceBillingService.java`、`m2_once_settlement`、`ADR-002` | 临时工单完成或终止后扫描入账与复核 | **已实现（ADR-002 已冻结，含留痕/调度局限）** | Q17、Q19 | BP-07 / UC-25、UC-26 | `m2_once_settlement`、`m2_assignment`、`m3_work_order` / 6.1、6.3 | E1 验证唯一 ¥86.67；**局限**：定时扫描默认关闭（HC-007）、按次同额复核清零审核人/理由/时间（HC-024） |
| **BR-18** | 长期合同自然月固定薪资与异常月人工复核：M4 独占写入 `m4_period_settlement`，按自然月核对发生项与 M3 凭证；无差异转 `RECORDED`，出现异常/请假/暂停/不足整月等保留 `base_amount` 置 `PENDING` 不自动扣款；管理员须待争议结案后一次性人工复核并留痕 `m4_adjustment`（确认原额亦留痕） | `PayrollService.java`、`MaintenanceService.java`（L78）、`m4_period_settlement`、`m4_adjustment`、`ADR-006` | 每月 1 日核算上月或管理员发起核薪/复核 | **已实现（含漏跑/漏检边界）** | Q17、Q18、Q19 | BP-07 / UC-25、UC-27 | `m4_period_settlement`、`m4_adjustment`、`m4_occurrence`、`m3_work_order`、`m3_exception` / 6.2、6.3 | E2 验证正常月 ¥2800；E6 补验异常月 ¥2800→¥2600 单次留痕；**局限**：`MaintenanceService.java:78` 写死 1 日零点错过永不补跑（HC-007）；`assertNoUnresolved` 漏检残留 `PENDING_VISIT`（HC-023） |
| **BR-19** | 两轨只读聚合对账与缺轨显式报错：M1 通过 `SettlementQueryProvider` 聚合 M2 按次与 M4 月薪只读 DTO，按角色严格过滤归属，`PENDING` 不计入已确认收支；任一轨道不可用返回 `503` 拒绝给出残缺总额 | `SettlementReadService.java`、`WorkerDeskView.tsx`、`M4ContractView.tsx`、`ADR-002` | 三角色查看个人账目或平台对账 | **Phase A 已修复劳务首页与深链** | Q19 | BP-07 / UC-25、UC-28 | `m2_once_settlement`、`m4_period_settlement`、`m1_user` / 6.4 | E7 验证双轨聚合与跨人越权拒绝；Phase A 修复劳务首页口径一致（HC-020）与深链直达薪资页（HC-014） |
| **BR-20** | 老人端适老化交互与离线演示边界：提供 18px 老人正文基准、大字模式持久化、高对比度主题、390px 移动单栏布局与浏览器后退导航；实时联调模式与离线演示模式应可清晰辨认 | `PortalSubViews.tsx`、`tokens.css`、`app.css`、`App.tsx`、`mockStore.tsx` | 老人日常浏览、预约、查看日程与费用 | **Phase A 已修复主干适老项（缺真机老人调研）** | Q02、Q03、Q20 | 全前端交互 / N4、N6 | 前端视图层 | Phase A 复验 390px 单栏（HC-005）与 18px/大字/高对比/后退键（HC-022）；**局限**：后端断网仍静默回退离线假数据写 `localStorage`（HC-015）、尚未开展真实老年用户可用性测试 |

---

## 二、S1 三案例贯通内部自检结论

按第二轮剪枝方案要求，在展开正文前已用以下三项核心案例校验总表是否贯通第 1—9 章：

1. **案例 A（退单保留预约，`BR-07`）**：`Q08` → 第 2 章 `FR-05`/`N3` → 第 3 章 `BP-04a` 泳道图（开工前退单取消旧单、释放双锁、排除原人重派；已开工拒单转异常）→ 第 4 章 `UC-11` 标准规约 → 第 5 章 `m2_reservation`(1) : `m2_assignment`(N) + `uk_m2_current` → 第 6 章处理 `2.4`（读 `D1/D2/D4`，写 `D2/D4`）→ 第 8 章跨模块单事务与有序锁设计 → 第 9 章 `E4` 正常通过 + 并发取消/退单死锁反例（`HC-003`）。**贯通无矛盾。**
2. **案例 B（合同发生项与全期原子排程，`BR-08`、`BR-09`）**：`Q09`/`Q10`/`Q11` → 第 2 章 `FR-06`/`FR-07` → 第 3 章 `BP-03` 签约冲突整批回滚与 `BP-04b` 请假/改约/暂停/解除 → 第 4 章 `UC-12`–`UC-16` → 第 5 章 `m4_service_contract` → `m4_recurring_plan` → `m4_occurrence` → `m3_work_order` 与 `m2_time_window_slot` 共享双锁 → 第 6 章处理 `3.1`–`3.5` → 第 8 章全期单事务原子编排与 `ADR-006（Proposed）` → 第 9 章 `E2`（4 单 8 锁 2800 元）、`E3`（末次冲突整批回滚）、`E5`（请假跨改约保留）及明确界定 Q11 不支持独立单次换日补排。**贯通无矛盾。**
3. **案例 C（异常月薪人工复核，`BR-16`、`BR-18`、`BR-19`）**：`Q16`/`Q18`/`Q19` → 第 2 章 `FR-10`/`FR-11`/`FR-12`/`N5` → 第 3 章 `BP-06` 凭证前置裁决与 `BP-07` 异常暂缓→管理员复核留痕→双方核对 → 第 4 章 `UC-23`/`UC-24`/`UC-27` → 第 5 章 `m3_exception` + `m4_period_settlement(base_amount, amount, differences)` + `m4_adjustment` → 第 6 章处理 `5.1`–`5.4` 与 `6.2`/`6.3`（仅写 `D6`）→ 第 8 章分轨写入与 M1 只读聚合（`ADR-002 Accepted`）→ 第 9 章 `E6` 实测（2800→2600 复核留痕对比机械扣 1/4 得 2100）及 `HC-007`/`HC-023` 边界披露。**贯通无矛盾。**

---

## 三、Q01—Q20 端到端双向追踪矩阵

| 问题 | 核心业务矛盾 | 战略目标 | 业务规则 | 细化需求 | 业务流程 | 系统用例 | 核心实体（表） | 逻辑处理 | 实测依据与当前判断 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Q01** | 人工/零散协调代价 vs 信息系统引入成本 | G1–G5 | BR-01..20 | 全域及可行性 | BP-01–07 | 全域（以协同主链路为核心） | 27 表共享业务标识 | 1.0–6.0 | 情境比较+成本临界公式，未测真实家庭节时；**有条件成立** |
| **Q02** | 三方利益诉求与决定权边界（含适老自主权） | G1 | BR-01、BR-20 | FR-01、FR-02、N1、N4 | BP-01–07 | UC-01、UC-02、UC-03 | `m1_user`、`m1_elder_profile`、`m1_worker_profile`、`sys_user_credential` | 1.1、1.3 | E7 越权拦截通过；受限于无开户、停用可读与登出残留；**部分支持** |
| **Q03** | 口语化家务诉求 vs 结构化目录与适老门槛 | G1 | BR-02、BR-20 | FR-03、FR-04、N4 | BP-01、BP-02 | UC-04、UC-05、UC-08 | `m1_service_item`、`m2_reservation_service`、`m3_work_order_service`、`m4_contract_service` | 1.3、2.2 | E1 组合项目与 390px/18px 适老复验通过；下架复查有缺口；**部分支持** |
| **Q04** | 工作量超窗与确认前变价如何维护选择权 | G1 | BR-03 | FR-05、N7 | BP-02 | UC-08 | `m2_reservation`、`m2_reservation_service` | 2.2、2.3 | E1 80m+40m=¥86.67、超窗拒绝与变价拦截通过；存在允许历史日期局限；**部分支持** |
| **Q05** | 长期技能能力 vs 单日接单意愿与连续空档 | G2 | BR-04、BR-05 | FR-06、FR-07 | BP-01、BP-02 | UC-06、UC-07、UC-08 | `m1_worker_skill`、`m2_availability`、`m2_time_window_slot` | 1.2、2.1、2.2、2.3 | M2 领域测试与 E1/E3 通过；待签合同激活漏查停用状态；**部分支持** |
| **Q06** | 多候选人选人公平性与派单结果可解释性 | G2 | BR-05 | FR-07、N8 | BP-02 | UC-08、UC-09 | `m2_assignment`、`m3_rating`、`m2_time_window_slot` | 2.2、2.3 | 算法确定性与表 8-2 敏感性复算成立；权重最优性未实证（ADR-005 待评审）；**有条件成立** |
| **Q07** | 临时与长期双轨争用同一人时间窗口 | G2 | BR-06、BR-11 | FR-07、FR-09、N2 | BP-02、BP-03 | UC-08、UC-13 | `m2_time_window_slot`、`m3_work_order` | 2.3、3.2 | E3 双向冲突与并发抢窗一单两锁通过；不含通勤缓冲；**支持（含假设边界）** |
| **Q08** | 无人接单、老人取消与劳务退单后的需求去向 | G2 | BR-07 | FR-08、N3 | BP-02、BP-04a | UC-09、UC-10、UC-11 | `m2_reservation`、`m2_assignment`、`m2_time_window_slot`、`m3_work_order` | 2.3、2.4、2.5 | E4 常规退单重派通过；取消与退单并发触发死锁；**部分支持** |
| **Q09** | 稳定固定合作动因 vs 每周重复预约摩擦 | G3 | BR-08 | FR-09 | BP-03 | UC-12、UC-13、UC-14 | `m4_service_contract`、`m4_recurring_plan`、`m4_recurring_plan_weekday`、`m4_contract_service`、`m4_occurrence` | 3.1、3.2 | E2 验证固定月周期 4 次上门与月薪建账；**支持** |
| **Q10** | 合同末次日期冲突与全期承诺原子性 | G3 | BR-06、BR-08 | FR-09、N2、N3 | BP-03 | UC-13 | `m4_occurrence`、`m2_time_window_slot`、`m3_work_order` | 3.2 | E3 验证末次冲突整笔回滚、前 3 日零占用；ADR-006 待评审；**支持（待评审定稿）** |
| **Q11** | 单周局部调整诉求 vs 合同请假与周期改约机制 | G3 | BR-09 | FR-10 | BP-04b | UC-15、UC-16 | `m4_change`、`m4_confirmation`、`m4_recurring_plan`、`m4_occurrence` | 3.3 | E5 验证请假跨改约保留；**单次换日补排未设计/未实现**；**部分覆盖（单次换日未实现）** |
| **Q12** | 合作终止与自动到期如何隔离历史与未来 | G3 | BR-09、BR-10 | FR-10、N8 | BP-04b、BP-06 | UC-15、UC-16、UC-23、UC-24 | `m4_service_contract`、`m4_recurring_plan`、`m4_change`、`m4_occurrence` | 3.3、3.4、3.5 | E5 常规暂停/恢复通过；停用账号死锁解约、争议阻断当日解约、定时默认关闭；**部分支持** |
| **Q13** | 上门履约必要联系资料 vs 最小必要隐私保护 | G4 | BR-01、BR-12 | FR-01、FR-11、N1 | BP-05 | UC-17、UC-18 | `m1_user`、`m1_elder_profile`、`m3_work_order` | 4.1 | E7 当日指派授权与越权拒绝通过；存在登出残留与停用可读缺口；**部分支持** |
| **Q14** | 线下到场事实如何形成低门槛可核验凭证 | G4 | BR-13 | FR-12、N1 | BP-05 | UC-19 | `m3_work_order`、`m3_fulfillment_record`、`m3_transition` | 4.2 | E1/E7 核码、错码失效通过；存在默认密钥重启失效与口头转告边界；**部分支持** |
| **Q15** | 约定服务时长 vs 实际耗时、早退与超时宽限 | G4 | BR-14、BR-16 | FR-13、N7 | BP-05、BP-06 | UC-20 | `m3_work_order`、`m3_fulfillment_record`、`m3_exception` | 4.3、5.2、5.4 | Phase A 15m 签退宽限复验通过；禁止提前签退且缺勤定时默认关闭；**部分支持** |
| **Q16** | 按时签退但漏做项目时的质量验收与裁决权 | G4 | BR-15、BR-16 | FR-14、FR-15、N5 | BP-05、BP-06 | UC-21、UC-22、UC-23、UC-24 | `m3_fulfillment_record`、`m3_rating`、`m3_exception`、`m2_time_window_slot` | 4.4、5.1、5.3 | E6 补验裁决回归老人确认、Phase A 终止释锁通过；缺老人停用兜底；**支持（含兜底边界）** |
| **Q17** | 统一工单体系下按次报价与周期月薪双轨核算 | G5 | BR-11、BR-17、BR-18 | FR-16、N7 | BP-07 | UC-25、UC-26、UC-27 | `m2_once_settlement`、`m4_period_settlement`、`m3_work_order` | 6.1、6.2 | E1（¥86.67）与 E2（¥2800）分表核算与防重通过；**支持** |
| **Q18** | 异常月禁止机械按次扣薪与人工复核留痕 | G5 | BR-18 | FR-15、FR-17、N5 | BP-06、BP-07 | UC-24、UC-26、UC-27 | `m4_period_settlement`、`m4_adjustment`、`m2_once_settlement` | 6.2、6.3 | E6 补验 2800→2600 留痕；存在残留待上门单漏检与按次同额复核无留痕；**部分支持** |
| **Q19** | 双方对账同源一致、防重防漏与自动维护 | G5 | BR-10、BR-17、BR-18、BR-19 | FR-16、FR-17、FR-18、N3、N5 | BP-07 | UC-25、UC-28 | `m2_once_settlement`、`m4_period_settlement`、`m4_adjustment` | 6.1、6.2、6.3、6.4 | Phase A 修复劳务收入口径与薪资深链；调度默认关闭且月结写死 1 日零点；**部分支持** |
| **Q20** | 引入信息系统的综合改善、新增负担与能力边界 | G1–G5 | BR-01..20 | 全部 FR 与 N1–N8 | BP-01–07 | UC-01–28 | 全部 27 表 | 1.0–6.0 | 原型一致性、适老布局与多轮反例已实测；真实家庭节时与老年实地可用性未测；**有条件成立** |

---

## 四、细化功能需求、数据存储与事件处理映射

> 数据存储精确映射第 5 章全部 27 张 SQL 表（合计 `6 + 5 + 7 + 5 + 1 + 3 = 27`）：`D1` 平台账号与目录库（`m1_*` 5 表 + `sys_user_credential`）；`D2` 预约与时间资源库（`m2_*` 前 5 表，不含按次账）；`D3` 长期合同库（`m4_*` 前 7 表，不含月薪与调整）；`D4` 工单与履约实绩库（`m3_*` 除异常外 5 表）；`D5` 异常与裁决案卷库（`m3_exception`）；`D6` 两轨账目与复核库（`m2_once_settlement`、`m4_period_settlement`、`m4_adjustment`）。

| 需求编号 | 需求摘要 | 关联用例 | 关联事件处理 | 读取存储 | 写入存储 |
| --- | --- | --- | --- | --- | --- |
| **FR-01** | 三角色实名登录、实时鉴权与个人档案维护 | UC-01、UC-02 | 1.1 | D1 | D1（更新档案） |
| **FR-02** | 平台账号状态启停与防管理员自停 | UC-03 | 1.3 | D1 | D1 |
| **FR-03** | 老人按类浏览上架服务目录 | UC-04 | 2.2 | D1 | 无 |
| **FR-04** | 管理员维护服务目录与上下架状态 | UC-05 | 1.3 | D1 | D1 |
| **FR-05** | 临时组合预约时长校验、报价预览与提交重核价 | UC-08 | 2.2、2.3 | D1、D2、D4 | D2（确认提交时） |
| **FR-06** | 劳务维护个人服务技能与单日可接单时段 | UC-06、UC-07 | 1.2、2.1 | D1、D2 | D1（技能）、D2（空档） |
| **FR-07** | 硬过滤与 `50R+30F+20L` 排序、双轨时间排他锁与建单 | UC-08、UC-09 | 2.3 | D1、D2、D4 | D2、D4 |
| **FR-08** | 无候选保留重试、老人取消与劳务开工前退单重派 | UC-09、UC-10、UC-11 | 2.3、2.4、2.5 | D1、D2、D4 | D2、D4 |
| **FR-09** | 长期合同提议预览、双方确认与全期原子排程建单 | UC-12、UC-13、UC-14 | 3.1、3.2 | D1、D2、D3、D4 | D2、D3、D4 |
| **FR-10** | 合同请假、未来改约、暂停/恢复、解除与到期自动维护 | UC-15、UC-16 | 3.3、3.4、3.5 | D1、D2、D3、D4 | D2、D3、D4 |
| **FR-11** | 本人上门任务查询与当日当次受限上门资料读取 | UC-17、UC-18 | 4.1 | D1、D4 | 无 |
| **FR-12** | 6 位一次性 HMAC 服务码签发与现场核验签到 | UC-19 | 4.2 | D1、D4 | D4 |
| **FR-13** | 到点签退、实耗分钟计算、15 分钟宽限与超时登记 | UC-20 | 4.3 | D4 | D4、D5（超宽限时） |
| **FR-14** | 老人独立完工确认与每单唯一服务评价 | UC-21、UC-22 | 4.4 | D4 | D4 |
| **FR-15** | 履约异常立案、未签到缺勤扫描与凭证前置互斥裁决 | UC-23、UC-24 | 5.1、5.2、5.3、5.4 | D2、D4、D5 | D2（终止释锁）、D4、D5 |
| **FR-16** | 按次报价入账与自然月固定薪资差异扫描 | UC-25 | 6.1、6.2 | D2、D3、D4、D5 | D2（回写完成）、D6 |
| **FR-17** | 按次异常费用与异常月薪的人工复核与调整留痕 | UC-26、UC-27 | 6.3 | D2、D3、D4、D5、D6 | D6 |
| **FR-18** | 两轨统一只读对账聚合与平台运营核对查询 | UC-25、UC-28 | 6.4、1.3 | D1、D2、D3、D4、D5、D6 | 无 |

---

## 五、用例与事件处理编号校准对照（保持稳定基线）

### 5.1 用例校准说明（保持 28 用例编号不变）
- 完整保留第一轮 `UC-01`–`UC-28` 编号，仅修正 **1 处参与者错漏**：`UC-19 现场核验签到` 在第一轮表 4-1/图 4-3 仅列“劳务”而漏列“老人（出码）”，本轮校准为**老人（签发出示服务码）与劳务人员（现场输入核验）共同参与**；同时将所有“三方/双方/对方”伪参与者替换为具体角色（老人、劳务人员、平台管理员，及 UML 泛化抽象角色“已登录用户”）。
- 历史 11 用例（`3e596bd`）至 28 用例映射沿用：`UC-01→01/02/03/28`、`UC-02→04/05/06`、`UC-03→18/25/26/28`、`UC-04→07`、`UC-05→08/09`、`UC-06→10/11`、`UC-07→17/19/20`、`UC-08→21/22`、`UC-09→23/24`、`UC-10→12/13/14`、`UC-11→15/16/27`。

### 5.2 事件处理校准说明（23 基线 → 25 完整校准）
保留第一轮 `1.1`–`6.4` 全部 23 个事件编号不变，仅针对源码真实存在却被首轮漏建的 **2 项后台定时/状态维护事件** 在对应组末尾追加编号，不打乱任何原有编号：
- **新增 `3.5`（时间事件：落地到期周期变动与回填发生项）**：对应 `MaintenanceService.java` L57–99，每日上海业务日落地已批准到期暂停/恢复/解除并回填已完成/终止发生项；
- **新增 `5.4`（时间事件：扫描未签到缺勤工单）**：对应 M3 定时维护逻辑，约定窗口结束仍处于 `PENDING_VISIT` 时登记 `ABSENT` 异常写入 `D4`/`D5` 并推送管理员待办（与 `5.2` 签退超时清晰分离）。
