# 5 数据建模

> 版本说明：本章已按 2026-12-29 四模块完整集成主干（提交 `002bbc2`）逐表核对 `backend/src/main/resources/db/{platform,dispatch,fulfillment,agreement}/01_schema.sql` 全部 27 张生产表。

系统采用模块化单体与单一 PostgreSQL 16 数据库（时区固定为 `Asia/Shanghai`），按“单写手、多读手”原则划分数据写入所有权：M1 平台底座独占 `m1_*` 与 `sys_*`（6 张表）、M2 派单与时间资源独占 `m2_*`（6 张表）、M3 统一履约独占 `m3_*`（6 张表）、M4 长期合同与月薪独占 `m4_*`（9 张表）。模块内部通过物理外键与数据库级约束保证强一致性，跨模块仅采用逻辑标识引用并在同一 Spring 事务内通过 Java Facade 核验，避免多分支 DDL 耦合。

> **真值依据**：M1–M4 共 27 张生产表严格对应 `backend/src/main/resources/db/platform/01_schema.sql`、`backend/src/main/resources/db/dispatch/01_schema.sql`、`backend/src/main/resources/db/fulfillment/01_schema.sql` 与 `backend/src/main/resources/db/agreement/01_schema.sql`，并经 Harness 隔离 PG16 逐模块与整包导入验证通过。

## 5.1 上下文数据模型

系统的上下文数据模型（概念 ER 图）如图 5-1 所示，从业务概念层面刻画四大领域的核心实体及其基数关系：

- **M1 平台底座域**：`用户账号`（`m1_user`）通过角色特化关联唯一`认证凭证`（`sys_user_credential`）以及各自专属的`老人档案`（`m1_elder_profile`）或`劳务档案`（`m1_worker_profile`）；`劳务档案`与`服务项目`（`m1_service_item`）之间为多对多技能关联。
- **M2 派单与时间资源域**：劳务发布多条`可用时段`（`m2_availability`）；老人发起`临时预约`（`m2_reservation`），可包含多个服务项，并经智能派单生成一次或多次`指派记录`（`m2_assignment`，退单重派时独立留痕）；`时间窗口占用`（`m2_time_window_slot`）作为全域共享排他资源，同时服务于临时预约与长期合同两条业务轨；临时完工后生成唯一`按次结算`（`m2_once_settlement`）。
- **M3 统一履约域**：临时预约与长期合同的每次上门均汇入统一的`履约工单`（`m3_work_order`），每张工单关联多项`工单服务快照`（`m3_work_order_service`）、唯一`履约实况`（`m3_fulfillment_record`）、多条不可变`状态迁移审计`（`m3_transition`）、零或多条`异常记录`（`m3_exception`）以及完工后最多一条`服务评价`（`m3_rating`）。
- **M4 长期合同与月薪域**：`服务合同`（`m4_service_contract`）包含多个不可变版本的`周期排班计划`（`m4_recurring_plan`），经由`合同变更请求`（`m4_change`）与双方`确认记录`（`m4_confirmation`）驱动生效，按全期展开为多条`计划上门发生项`（`m4_occurrence`），并按自然月生成`周期薪资结算`（`m4_period_settlement`）及`薪资复核台账`（`m4_adjustment`）。

![图 5-1 系统上下文数据模型（概念 ER 图）](../assets/diagrams-img/fig-5-1-context-erd.png)

**图 5-1 系统上下文数据模型（概念 ER 图）**（图源：`report/assets/diagrams-src/fig-5-1-context-erd.mmd`）

## 5.2 基于键的数据模型

基于键的数据模型（逻辑 ER 图）如图 5-2 所示，在概念模型基础上明确了全部实体的主键（PK）、物理外键（FK）、多对多关联分解表以及跨模块逻辑引用边界：

1. **多对多关联分解**：系统将四组业务多对多关系全部显式拆分为复合主键关联表，包括 `m1_worker_skill(worker_id, service_id)`、`m2_reservation_service(reservation_id, service_id)`、`m3_work_order_service(order_id, service_id)`、`m4_contract_service(plan_id, service_id)`，以及周规则多选表 `m4_recurring_plan_weekday(plan_id, weekday)` 和双签确认表 `m4_confirmation(change_id, actor_id)`。
2. **角色一致性复合外键**：`m1_user` 建立唯一约束 `uk_m1_user_id_role(user_id, role)`，`m1_elder_profile` 与 `m1_worker_profile` 分别以常量列 `user_role='ELDER'` / `'WORKER'` 构成复合外键引用 `m1_user(user_id, role)`，从数据库层根绝“管理员或错误角色挂接业务档案”的脏数据。
3. **跨模块逻辑引用与稳定标识**：所有业务标识采用最多 32 字符的稳定字符串（`varchar(32)`）。例如 `m2_assignment.order_id`、`m3_work_order.(source_type, source_id, visit_id, plan_id)`、`m2_time_window_slot.(owner_id, source_id, visit_id)` 均为跨模块逻辑引用，不在数据库层建立跨模块物理外键，而在同一事务中经由 `com.homecare.contract` 的 Java Facade 校验存在性与状态。

![图 5-2 基于键的数据模型（逻辑 ER 图）](../assets/diagrams-img/fig-5-2-key-erd.png)

**图 5-2 基于键的数据模型（逻辑 ER 图）**（图源：`report/assets/diagrams-src/fig-5-2-key-erd.mmd`）

## 5.3 具备完整属性的数据模型

具备完整属性的物理数据模型如图 5-3 所示，在字段类型、精度及 PostgreSQL 16 专属约束层面落实了全部核心业务不变量：

1. **排他时间窗口与防重叠约束（`btree_gist`）**：`m2_availability` 与 `m2_time_window_slot` 均引入 `btree_gist` 扩展，通过 `EXCLUDE USING gist (..., tsrange(service_date+start_time, service_date+end_time, '[)') WITH &&)` 强制同一劳务的可用段不重叠，并强制同一账号（`owner_id`）处于 `LOCKED` 状态的时间占用严格互斥。区间采用左闭右开 `[)` 与分钟粒度（`extract(second)=0`、`start_time < end_time < '24:00'`），使 `09:00–10:00` 与 `10:00–11:00` 可合法相接而 `09:59` 立即触发冲突。同理，`m4_recurring_plan` 对 `status='EFFECTIVE'` 的条款版本施加 `daterange(effective_from, effective_to, '[)')` 排他约束。
2. **部分唯一索引（Partial Unique Index）防并发双活**：
   - `uk_m2_current`：保证同一临时预约在 `ACTIVE` / `FINISHED` 状态最多仅有一条有效指派，同时保留历史 `RETURNED` 退单记录；
   - `uk_m3_reservation_live`：保证同一临时预约未取消的有效履约工单唯一；
   - `uk_m3_open_case`：保证同一工单同一时刻最多存在一条未裁决（`decision IS NULL`）的异常单；
   - `uk_m4_pending` 与 `uk_m4_live_day`：保证同一合同最多一条待确认变更，且同一业务日最多一条未取消发生项。
3. **幂等键、金额精度与核验安全约束**：`m3_work_order` 通过 `idempotency_key = source_type || ':' || visit_id` 及 `payload_hash(char(64))` 实现跨轨幂等建单；所有金额统一采用 `numeric(10,2)` 且非负；`m3_work_order` 通过 `CHECK` 约束强制非 `PENDING_VISIT` 状态必须清空 `code_digest` 与 `code_expires_at`，杜绝服务码过期残留；`m3_fulfillment_record` 强制校验 `actual_minutes = floor(extract(epoch FROM checkout_at - checkin_at)/60)` 与非空完工说明；`m1_service_id_seq`（起始值 6）保障服务目录并发安全编号。

![图 5-3 具备完整属性的数据模型（物理 ER 图）](../assets/diagrams-img/fig-5-3-full-erd.png)

**图 5-3 具备完整属性的数据模型（物理 ER 图）**（图源：`report/assets/diagrams-src/fig-5-3-full-erd.mmd`）

## 5.4 实体定义表格

系统 27 张数据表的详细字段类型、键约束与业务含义按所属写入模块分别列于表 5-1 至表 5-4。全部 27 张表均已在 PostgreSQL 16 建表并通过四模块独立约束脚本与整包 SQL 导入验证。

**表 5-1 M1 平台底座域实体定义表（6 表，已实现）**

| 实体 / 表名 | 关键字段与数据类型 | 主键 / 外键与索引 | 核心检查与唯一约束 | 业务含义 |
| :--- | :--- | :--- | :--- | :--- |
| `m1_user` | `user_id varchar(32)`, `role varchar(8)`, `name varchar(64)`, `phone varchar(32)`, `status varchar(8)` | PK: `user_id`；索引 `ix_m1_user_role_status(role, status)` | `UNIQUE(phone)`, `UNIQUE(user_id, role)`；`role IN (ELDER, WORKER, ADMIN)`；`status IN (ACTIVE, PAUSED)` | 三端共用账号主表，支撑身份与状态校验 |
| `sys_user_credential` | `user_id varchar(32)`, `password_hash varchar(100)`, `updated_at timestamptz` | PK/FK: `user_id -> m1_user(user_id) ON DELETE CASCADE` | `password_hash NOT NULL` | 独立凭证表，仅供认证流程读取，与业务资料隔离 |
| `m1_elder_profile` | `user_id varchar(32)`, `user_role varchar(8)`, `age smallint`, `address varchar(255)`, `emergency_note text` | PK: `user_id`；复合 FK: `(user_id, user_role) -> m1_user(user_id, role)` | `user_role = 'ELDER'`, `age >= 0` | 老人专属档案，保存住址与紧急备注 |
| `m1_worker_profile` | `user_id varchar(32)`, `user_role varchar(8)`, `rating numeric(3,2)`, `completed_orders int`, `available_summary text` | PK: `user_id`；复合 FK: `(user_id, user_role) -> m1_user(user_id, role)` | `user_role = 'WORKER'`, `rating BETWEEN 1 AND 5`, `completed_orders >= 0` | 劳务人员展示档案（摘要不参与排他时间锁） |
| `m1_service_item` | `service_id varchar(32)`, `category varchar(32)`, `name varchar(64)`, `default_duration_min int`, `hourly_rate numeric(10,2)`, `is_active boolean`, `description text` | PK: `service_id`；索引 `ix_m1_service_active_category(is_active, category)`；序列 `m1_service_id_seq` | `category IN (保洁整理, 衣物洗护, 居家做饭, 日常协助)`；`default_duration_min > 0`；`hourly_rate >= 0` | 线上服务大厅目录，停用时保留原标识 |
| `m1_worker_skill` | `worker_id varchar(32)`, `service_id varchar(32)` | 复合 PK: `(worker_id, service_id)`；FK 分别引用 `m1_worker_profile`、`m1_service_item`；反向索引 `ix_m1_skill_service_worker` | 复合主键防止技能重复登记 | 劳务与服务项目多对多技能关联表 |

**表 5-2 M2 派单与时间资源域实体定义表（6 表，已实现）**

| 实体 / 表名 | 关键字段与数据类型 | 主键 / 外键与索引 | 核心检查与唯一约束 | 业务含义 |
| :--- | :--- | :--- | :--- | :--- |
| `m2_availability` | `availability_id varchar(32)`, `worker_id varchar(32)`, `service_date date`, `start_time time`, `end_time time` | PK: `availability_id` | 分钟粒度且 `start_time < end_time < 24:00`；`EXCLUDE USING gist` 禁止同一劳务时段重叠 | 劳务发布的单日可接单时间段 |
| `m2_reservation` | `reservation_id varchar(32)`, `elder_id varchar(32)`, `request_id varchar(32)`, `status varchar(32)`, `note text`, `service_date date`, `start_time/end_time time`, `created_at timestamptz` | PK: `reservation_id`；索引 `ix_m2_elder_day(elder_id, service_date)` | `UNIQUE(elder_id, request_id)` 防重复提交；状态限定 `PENDING_MATCH / MATCHED / NO_CANDIDATE / CANCELLED / FINISHED` | 老人发起的临时预约主单 |
| `m2_reservation_service` | `reservation_id varchar(32)`, `service_id varchar(32)`, `minutes int`, `hourly_rate numeric(10,2)` | 复合 PK: `(reservation_id, service_id)`；FK: `reservation_id -> m2_reservation` | `minutes BETWEEN 1 AND 1439`, `hourly_rate >= 0` | 临时预约包含的组合服务项与锁定时薪快照 |
| `m2_assignment` | `assignment_id varchar(32)`, `reservation_id varchar(32)`, `worker_id varchar(32)`, `score numeric(6,3)`, `reason text`, `status varchar(32)`, `order_id varchar(32)`, `created_at/ended_at timestamptz`, `end_reason text` | PK: `assignment_id`；FK: `reservation_id -> m2_reservation`；部分唯一索引 `uk_m2_current` | `UNIQUE(reservation_id, worker_id)`；`UNIQUE(order_id)`；`score BETWEEN 0 AND 100`；状态 `ACTIVE / RETURNED / CANCELLED / FINISHED` | 每次自动派单与退单重派的独立留痕记录 |
| `m2_time_window_slot` | `slot_id varchar(32)`, `owner_id varchar(32)`, `owner_role varchar(32)`, `source_type varchar(32)`, `source_id varchar(32)`, `visit_id varchar(32)`, `status varchar(32)`, `service_date date`, `start_time/end_time time` | PK: `slot_id`；索引 `ix_m2_source(source_type, source_id, service_date)` | `UNIQUE(source_type, visit_id, owner_role)`；`EXCLUDE USING gist ... WHERE status='LOCKED'` 跨轨排他双锁 | 临时预约与长期合同共用的双方时间资源占用表 |
| `m2_once_settlement` | `settlement_id varchar(32)`, `order_id varchar(32)`, `assignment_id varchar(32)`, `elder_id/worker_id varchar(32)`, `period_label text`, `quoted_amount/amount numeric(10,2)`, `status varchar(32)`, `reviewer_id`, `review_note`, `reviewed_at` | PK: `settlement_id`；FK: `assignment_id -> m2_assignment`；`UNIQUE(order_id)`, `UNIQUE(assignment_id)` | `elder_id <> worker_id`；非 `ADJUSTED` 时 `amount = quoted_amount`；`ADJUSTED` 必含审核人、理由与时间 | 临时预约按次结算账单（由 M2 独占写入） |

**表 5-3 M3 统一履约域实体定义表（6 表，已实现）**

| 实体 / 表名 | 关键字段与数据类型 | 主键 / 外键与索引 | 核心检查与唯一约束 | 业务含义 |
| :--- | :--- | :--- | :--- | :--- |
| `m3_work_order` | `order_id varchar(32)`, `source_type/source_id/visit_id/plan_id`, `idempotency_key varchar(80)`, `payload_hash char(64)`, `status varchar(32)`, `code_digest text`, `code_expires_at timestamptz`, `failed_attempts int`, `elder_id/worker_id`, `service_date/start_time/end_time` | PK: `order_id`；部分唯一索引 `uk_m3_reservation_live`；3 个查询索引（按劳务日、老人日、来源） | `UNIQUE(idempotency_key)`；`UNIQUE(source_type, visit_id)`；`idempotency_key = source_type \|\| ':' \|\| visit_id`；非待上门必清空 `code_digest` | 临时与合同双轨汇入的统一上门履约工单 |
| `m3_work_order_service` | `order_id varchar(32)`, `service_id varchar(32)`, `minutes int`, `service_name text` | 复合 PK: `(order_id, service_id)`；FK: `order_id -> m3_work_order` | `minutes BETWEEN 1 AND 1439` | 工单生成时冻结的上门服务内容快照 |
| `m3_fulfillment_record` | `record_id varchar(32)`, `order_id varchar(32)`, `checkin_at/checkout_at/confirmed_at timestamptz`, `actual_minutes int`, `summary text` | PK: `record_id`；FK/UNIQUE: `order_id -> m3_work_order` | `checkout_at >= checkin_at` 且完工说明非空；`actual_minutes` 精确等于分钟向下取整差值；`confirmed_at >= checkout_at` | 与工单 1:1 的签到、签退与老人确认实况记录 |
| `m3_transition` | `event_id varchar(32)`, `order_id varchar(32)`, `from_status/to_status varchar(32)`, `actor_id varchar(32)`, `reason text`, `created_at timestamptz` | PK: `event_id`；FK: `order_id -> m3_work_order`；索引 `ix_m3_events(order_id, created_at)` | 状态限定工单 7 态枚举 | 仅追加的工单状态迁移审计日志 |
| `m3_exception` | `case_id varchar(32)`, `order_id varchar(32)`, `kind varchar(32)`, `reported_by varchar(32)`, `reason text`, `decision varchar(32)`, `reviewer_id`, `review_note`, `reviewed_at` | PK: `case_id`；FK: `order_id -> m3_work_order`；部分唯一索引 `uk_m3_open_case` | `kind IN (LATE, ABSENT, MISSED, OVERTIME, INCOMPLETE, DISPUTE)`；裁决四字段同空或同非空 | 履约异常事实与平台裁决轨迹 |
| `m3_rating` | `order_id varchar(32)`, `rating smallint`, `comment text`, `created_at timestamptz` | PK/FK: `order_id -> m3_work_order` | `rating BETWEEN 1 AND 5` | 工单完成并确认后每单唯一的服务评价 |

**表 5-4 M4 长期合同与月薪域实体定义表（9 表，已实现）**

| 实体 / 表名 | 关键字段与数据类型 | 主键 / 外键与索引 | 核心检查与唯一约束 | 业务含义 |
| :--- | :--- | :--- | :--- | :--- |
| `m4_service_contract` | `contract_id`, `elder_id`, `worker_id`, `initiator_id`, `request_id`, `status`, `start_date`, `end_date`, `renewed_from`, `created_at timestamptz` | PK: `contract_id`；自引用 FK: `renewed_from`；索引 `ix_m4_parties` | `elder_id <> worker_id`；`initiator_id IN (elder_id, worker_id)`；`end_date >= start_date`；`UNIQUE(initiator_id, request_id)` | 固定双方的有限期长期服务合同主表 |
| `m4_recurring_plan` | `plan_id`, `contract_id`, `version_no`, `frequency(WEEKLY/MONTHLY)`, `month_day`, `start_time/end_time`, `effective_from/to`, `status`, `monthly_salary numeric(10,2)` | PK: `plan_id`；FK: `contract_id -> m4_service_contract` | `UNIQUE(contract_id, version_no)`；`UNIQUE(contract_id, plan_id)`；`EXCLUDE USING gist` 保证生效版本区间不重叠 | 不可变合同条款与周期排班版本表 |
| `m4_recurring_plan_weekday` | `plan_id varchar(32)`, `weekday int` | 复合 PK: `(plan_id, weekday)`；FK: `plan_id -> m4_recurring_plan` | `weekday BETWEEN 1 AND 7`（ISO 星期） | 周频合同约定的上门星期集合 |
| `m4_contract_service` | `plan_id varchar(32)`, `service_id varchar(32)`, `minutes int` | 复合 PK: `(plan_id, service_id)`；FK: `plan_id -> m4_recurring_plan` | `minutes BETWEEN 1 AND 1439` | 按合同版本约定的组合服务时长 |
| `m4_change` | `change_id`, `contract_id`, `plan_id`, `kind(SIGN/AMEND/PAUSE/RESUME/LEAVE/TERMINATE)`, `effective_date`, `proposer_id`, `reason`, `status`, `created_at timestamptz` | PK: `change_id`；复合 FK: `(contract_id, plan_id)`；部分唯一索引 `uk_m4_pending` | 同一合同最多一条 `PENDING` 变更 | 签约、改约、请假、暂停、解除等双方协商请求 |
| `m4_confirmation` | `change_id varchar(32)`, `actor_id varchar(32)`, `approved boolean`, `created_at timestamptz` | 复合 PK: `(change_id, actor_id)`；FK: `change_id -> m4_change` | 不可覆盖的参与方表决记录 | 老人与劳务对变更请求的双方确认凭据 |
| `m4_occurrence` | `visit_id`, `contract_id`, `plan_id`, `service_date`, `status(SCHEDULED/CANCELLED/FINISHED)`, `order_id` | PK: `visit_id`；复合 FK: `(contract_id, plan_id)`；部分唯一索引 `uk_m4_live_day` | `UNIQUE(plan_id, service_date)`；`UNIQUE(order_id)` | 合同全期展开后每次上门的稳定发生项 |
| `m4_period_settlement` | `settlement_id`, `contract_id`, `elder_id/worker_id`, `period_label`, `base_amount/amount numeric(10,2)`, `status`, `created_at timestamptz`, `period_start/end`, `differences jsonb` | PK: `settlement_id`；FK: `contract_id -> m4_service_contract` | `UNIQUE(contract_id, period_start, period_end)`；自然月整月校验；`jsonb_typeof(differences)='array'`；非 `ADJUSTED` 保持 `amount = base_amount` | 长期合同按自然月记录的固定薪资与履约差异表 |
| `m4_adjustment` | `adjustment_id`, `settlement_id`, `reviewer_id`, `reason text`, `old_amount/new_amount numeric(10,2)`, `created_at timestamptz` | PK: `adjustment_id`；FK: `settlement_id -> m4_period_settlement` | `length(trim(reason)) > 0`；金额非负 | 异常月薪资人工复核台账（确认原额亦留痕） |
