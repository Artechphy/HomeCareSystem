# 全链路一致性追踪矩阵（Traceability Matrix）

用于校验模板注意事项第 8 条（分析、设计、实现前后一致；未实现项在第 9 章如实说明）。以核心功能域为主线，串联第 2 章需求（`FR-M1-01`–`FR-M4-02`，共 10 条）、第 4 章用例（`UC-01`–`UC-11`，共 11 个）、第 5 章数据表（27 张真实生产表）、第 6 章功能分解与 1 层 DFD 处理号（`1.0`–`4.0` / `1.1`–`4.3`）及联合验收场景（依据 `harness/status.md` 与 `backend/src/main/resources/db/` 真实 SQL）。

场景编号用于回查[验收标准](../harness/acceptance/README.md)，不代表该需求已完整覆盖。结果见[状态](../harness/status.md)，截图与文字修订见[改稿清单](gap-and-consistency.md)。

## 核心功能域追踪表

| 模块 | 功能域（第 2/4 章） | 第 5 章数据表（真值来源） | 第 6 章 DFD 域 | 验收场景 |
| --- | --- | --- | --- | --- |
| **M1 平台底座** | 账号登录、三角色鉴权（ELDER/WORKER/ADMIN）、个人档案、账号启停、服务目录、技能维护 | `m1_user`, `sys_user_credential`, `m1_elder_profile`, `m1_worker_profile`, `m1_service_item`, `m1_worker_skill`（`backend/src/main/resources/db/platform/01_schema.sql`） | `1.0` / `D1` | E1, E7 |
| **M1 平台聚合** | 受限上门资料查询（`no-store`）、双轨账单只读聚合、运营概览 | 跨模块只读 DTO（见 `ADR-002` 与 `VisitContactFacade`） | `1.0` / `1.3` | E1, E2, E7 |
| **M2 派单与资源** | 劳务可用段发布/撤回、老人选窗组合预约、双锁占用、R/F/L 派单评分、开工前退单重派、按次结算 | `m2_availability`, `m2_reservation`, `m2_reservation_service`, `m2_assignment`, `m2_time_window_slot`, `m2_once_settlement`（`backend/src/main/resources/db/dispatch/01_schema.sql`） | `2.0` / `D2` | E1, E3, E4 |
| **M3 工单履约** | 跨轨幂等统一建单、服务项快照、6 位服务码签到、宽限窗签退、老人确认完工、异常申诉与平台裁决、服务评价 | `m3_work_order`, `m3_work_order_service`, `m3_fulfillment_record`, `m3_transition`, `m3_exception`, `m3_rating`（`backend/src/main/resources/db/fulfillment/01_schema.sql`） | `3.0` / `D3` | E1, E4, E6, E7 |
| **M4 合同与月薪** | 有限期长期合同、周期排班计划、全期时间占用与批量建单、合同变更/请假/改约/解除、双方确认、月度周期结算与人工复核 | `m4_service_contract`, `m4_recurring_plan`, `m4_recurring_plan_weekday`, `m4_contract_service`, `m4_change`, `m4_confirmation`, `m4_occurrence`, `m4_period_settlement`, `m4_adjustment`（`backend/src/main/resources/db/agreement/01_schema.sql`） | `4.0` / `D4` | E2, E3, E5, E6 |

## 细粒度回查清单（与第 2 / 4 / 5 / 6 章严格一致）

| 需求号 (FR，第 2 章表 2-2) | 用例号 (UC，第 4 章表 4-1) | 业务细分操作 | DFD 处理号（第 6 章） | 关联数据表（第 5 章） | 核对入口 |
| --- | --- | --- | --- | --- | --- |
| `FR-M1-01` 三角色登录鉴权、个人档案维护与账号启停管理 | `UC-01` 登录鉴权与档案管理 | P1、P4 | `1.0` / `1.1` | `m1_user`, `sys_user_credential`, `m1_elder_profile`, `m1_worker_profile` | E7 |
| `FR-M1-02` 线上服务目录浏览/维护与劳务技能多选管理 | `UC-02` 服务目录浏览与技能维护 | P2、P3 | `1.0` / `1.2` | `m1_service_item`, `m1_worker_skill` | [平台设计](../docs/business/platform.md) |
| `FR-M1-03` 受限上门资料读取与两轨账单只读聚合 | `UC-03` 上门资料受限查询与两轨对账 | P5、P6 | `1.0` / `1.3` | 只读桥接 `m1_elder_profile` + `m2_once_settlement` + `m4_period_settlement` | E1、E7 |
| `FR-M2-01` 劳务单日可用时段发布、合并覆盖校验与安全撤回 | `UC-04` 发布与撤回可用时段 | D1 | `2.0` / `2.1` | `m2_availability`, `m2_time_window_slot` | E1、E3 |
| `FR-M2-02` 老人组合服务报价预览、临时预约提交与可解释自动派单 | `UC-05` 临时组合服务预约与智能派单 | D2、D3 | `2.0` / `2.2` | `m2_reservation`, `m2_reservation_service`, `m2_assignment`, `m2_time_window_slot` | E1、E3 |
| `FR-M2-03` 开工前退单自动重派、取消预约与临时按次结算 | `UC-06` 开工前退单重派（含取消与按次结算） | D4、D5、D6 | `2.0` / `2.3` | `m2_assignment`, `m2_time_window_slot`, `m2_once_settlement` | E1、E4 |
| `FR-M3-01` 跨轨幂等统一建单、服务码签发/核验签到、签退与完工确认 | `UC-07` 现场服务码签到与完工签退；`UC-08` 老人完工确认与评价（确认段） | F1、F2、F3、F4 | `3.0` / `3.1`、`3.2` | `m3_work_order`, `m3_work_order_service`, `m3_fulfillment_record`, `m3_transition` | E1、E2、E7 |
| `FR-M3-02` 履约异常上报、平台裁决（退回确认/终止）与完工后评价 | `UC-08` 老人完工确认与评价（评价段）；`UC-09` 履约异常上报与平台裁决 | F4、F5、F6 | `3.0` / `3.3` | `m3_exception`, `m3_rating`, `m3_transition` | E1、E6 |
| `FR-M4-01` 有限期长期合同条款提议、全期预览、双签全期排班与批量建单 | `UC-10` 长期服务合同提议与双签全排 | C1、C2 | `4.0` / `4.1` | `m4_service_contract`, `m4_recurring_plan`, `m4_recurring_plan_weekday`, `m4_contract_service`, `m4_confirmation`, `m4_occurrence` | E2、E3 |
| `FR-M4-02` 合同改约/请假/暂停/恢复/解除与自然月固定薪资复核 | `UC-11` 合同协商变更与月度薪资复核 | C3、C4、C5 | `4.0` / `4.2`、`4.3` | `m4_change`, `m4_confirmation`, `m4_occurrence`, `m4_period_settlement`, `m4_adjustment` | E5、E6 |
