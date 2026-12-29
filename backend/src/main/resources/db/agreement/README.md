# M4 长期合同与周期薪资 SQL

使用全新 PostgreSQL 16 数据库。依次以 `psql -X -v ON_ERROR_STOP=1 -f` 执行 [建表](01_schema.sql)、[种子](02_seed.sql)、[检查](../../../../../../harness/tests/database/agreement/03_verify_constraints.sql)。检查内部回滚。脚本用于首次导入，重复使用需另建空库。M2、M4 需允许安装 btree_gist。跨模块引用仅在四份数据合并后核验。

建表脚本与 `harness/tests/contracts/database/m4_contract/` 中的评审稿一致，表前缀 `m4_`，错误码段 `14000-14999`，报告图前缀 `m4_fig_`。

## 表与职责

| 表 | 职责 | 关键约束 |
|---|---|---|
| `m4_service_contract` | 固定双方的有限期合同（状态、起止日、发起人/requestId、续约来源） | 双方不得相同；发起人须为合同一方且止日不早于起日；`(initiator_id, request_id)` 唯一（提案幂等） |
| `m4_recurring_plan` | 不可变条款版本，生效区间 `[effective_from, effective_to)` | 周月规则与 `month_day` 互斥；整分钟窗口且 `start < end < 24:00`；同一合同 EFFECTIVE 版本的生效区间由 gist 排他约束保证不重叠 |
| `m4_recurring_plan_weekday` | 周规则的 ISO 星期集合（周一=1） | 主键 `(plan_id, weekday)`，1–7 |
| `m4_contract_service` | 按版本约定的服务分钟数 | 主键 `(plan_id, service_id)`，分钟 1–1439 |
| `m4_change` | 双方确认的签约/改约/暂停/恢复/请假/解除请求 | 每合同仅一条 PENDING（部分唯一索引 `uk_m4_pending`）；`(contract_id, plan_id)` 物理外键指向条款版本 |
| `m4_confirmation` | 参与方对请求的不可覆盖决定，`actor_id='SYSTEM'` 记录落地标记 | 主键 `(change_id, actor_id)`；表决只插入不更新 |
| `m4_occurrence` | 展开后每次上门的稳定标识 `(plan_id, service_date)` | 同一版本同日唯一；同一合同同日最多一条非 CANCELLED 发生项（部分唯一索引 `uk_m4_live_day`）；`order_id` 唯一 |
| `m4_period_settlement` | 按自然月记录固定薪资、约定额与差异 | `period_start` 为月初且 `period_end` 为次月初；`differences` 为 jsonb 数组；未调整（非 ADJUSTED）时 `amount = base_amount`，禁止未复核自动扣减 |
| `m4_adjustment` | 薪资复核台账，确认原额也留痕 | 理由非空；记录复核前后金额与复核人 |

## 字段字典与演示数据

- 字段语义、组合约束与演示数据 `C1`、`P1`、`V1`–`V4`、`H1`、`B2` 见 [M4 数据模型](../../../../../../archive/design/baseline/development-design/m4-contract/03-data-model.md) 与 [开发包说明](../../../../../../harness/tests/contracts/README.md)。
- 种子中 `C1` 合同期为 2027 年 1 月，`P1` 每周一 09:00–11:00（SVC-01 80 分钟 + SVC-02 40 分钟），`V1`–`V4` 对应 2027-01-04/11/18/25 并关联 M3 工单 `O2`–`O5`；`B2` 为 2800 元待核计划，只有复核或月结后才计入已登记金额。
- `03_verify_constraints.sql` 在回滚事务内验证：周规则写 `month_day` 违反检查约束、未复核直接改额违反 `amount = base_amount`、重复发生项违反唯一约束。
