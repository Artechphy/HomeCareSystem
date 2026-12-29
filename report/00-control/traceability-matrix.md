# 全链路一致性追踪矩阵（Traceability Matrix）

用于校验模板注意事项第 8 条（分析、设计、实现前后一致；未实现项在第 9 章如实说明）。以核心功能域为主线，串联第 2 章需求、第 4 章用例、第 5 章数据表、第 6 章 DFD 处理号、联合验收场景与主干实装状态（依据 `harness/status.md` 与 `database/` 真实 SQL）。

## 核心功能域追踪表

| 模块 | 功能域（第 2/4 章） | 第 5 章数据表（真值来源） | 验收场景 | 主干实现状态（第 9 章口径） |
| --- | --- | --- | --- | --- |
| **M1 平台底座** | 账号登录、三角色鉴权（ELDER/WORKER/ADMIN）、服务目录、技能维护 | `m1_user`, `sys_user_credential`, `m1_elder_profile`, `m1_worker_profile`, `m1_service_item`, `m1_worker_skill`（`database/m1_platform/01_schema.sql`） | E1, E7 | **已实现并接入真 UI**；M1 Maven 10 项测试通过；真实登录/目录 HTTP 200 |
| **M1 平台聚合** | 受限上门资料展示、双轨账单只读聚合 | 跨模块只读 DTO（见 `ADR-002`） | E1, E2, E7 | **部分实现**；上门资料与完整两轨账单聚合待核查补全 |
| **M2 派单与资源** | 劳务可用段发布、老人选窗组合预约、双锁占用、派单评分、开工前退单与重派、按次结算 | `m2_availability`, `m2_reservation`, `m2_reservation_service`, `m2_assignment`, `m2_time_window_slot`, `m2_once_settlement`（`database/m2_dispatch/01_schema.sql`） | E1, E3, E4 | **后端已实现，缺真实前端 UI**；M2 独立 25 断言通过，E1/E4 真实 HTTP+实库通过；并发保存点与持久评分待核验 |
| **M3 工单履约** | 统一履约工单、服务项快照、服务码签到、老人确认完工、异常申诉与平台裁决、服务评价 | `m3_work_order`, `m3_work_order_service`, `m3_fulfillment_record`, `m3_transition`, `m3_exception`, `m3_rating`（`database/m3_fulfillment/01_schema.sql`） | E1, E4, E6, E7 | **已实现并接入真 UI**；11 项实库夹具测试通过，E1/E4/非合同 E7 通过；真实异常结算与完整浏览器闭环待验 |
| **M4 合同与月薪** | 长期服务合同、周期排班计划、全期时间占用与建单、合同变更/改约、双方确认、月度周期结算与薪资调整 | 设计参考：`m4_service_contract`, `m4_recurring_plan`, `m4_recurring_plan_weekday`, `m4_contract_service`, `m4_change`, `m4_confirmation`, `m4_occurrence`, `m4_period_settlement`, `m4_adjustment`（`contracts/shared/development-kit/database/m4_contract/01_schema.sql`） | E2, E3, E5, E6 | **主干未实现（仅占位与开发包参考 SQL）**；E2/E3/E5/E6 阻塞；第 9 章必须明确声明为“已完成分析与设计，代码尚未合入主干” |

## 细粒度回查清单（撰写完第 2/4/5/6 章后逐项补齐编号）

| 需求号 (FR) | 用例号 (UC) | DFD 处理号 | 关联数据表 | 实现状态 | 对应第 9 章截图/说明 |
| --- | --- | --- | --- | --- | --- |
| FR-M1-01 登录与角色鉴权 | UC-01 | P1.1 | `m1_user`, `sys_user_credential` | 已实现 | 待补 `fig-9-1` |
| FR-M1-02 服务目录与技能维护 | UC-02 | P1.2 | `m1_service_item`, `m1_worker_skill` | 已实现 | 待补 `fig-9-2` |
| FR-M2-01 可用段发布与窗口校验 | UC-03 | P2.1 | `m2_availability`, `m2_time_window_slot` | 后端已实现/无真 UI | 第 9 章以接口/测试说明 |
| FR-M2-02 临时组合预约与智能派单 | UC-04 | P2.2 | `m2_reservation`, `m2_assignment`, `m2_once_settlement` | 后端已实现/无真 UI | 第 9 章以 E1 联调说明 |
| FR-M2-03 开工前退单与重派 | UC-05 | P2.3 | `m2_assignment`, `m2_time_window_slot` | 后端已实现/无真 UI | 第 9 章以 E4 联调说明 |
| FR-M3-01 服务码签到与完工确认 | UC-06 | P3.1 | `m3_work_order`, `m3_fulfillment_record`, `m3_transition` | 已实现 | 待补 `fig-9-3` |
| FR-M3-02 履约异常裁决与评价 | UC-07 | P3.2 | `m3_exception`, `m3_rating` | 部分验证 | 待补 `fig-9-4` |
| FR-M4-01 长期合同确认与全期排班 | UC-08 | P4.1 | `m4_service_contract`, `m4_recurring_plan`, `m4_occurrence` | 未实现 | 第 9 章未实现功能表说明 |
| FR-M4-02 合同改约与月度周期结算 | UC-09 | P4.2 | `m4_change`, `m4_period_settlement`, `m4_adjustment` | 未实现 | 第 9 章未实现功能表说明 |
