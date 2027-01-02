# 5 数据建模

数据建模的任务不是直接抄写数据库建表脚本，而是从居家养老业务的现实单据与约束出发，经历“概念实体识别—键与联系推导—完整属性与规范化检验—约束与反例走查”四步，确保模型既能回答第一章提出的核心研究问题（尤其是双轨共享时间资源 `Q07/Q10`、退单保留预约 `Q08`、条款版本追溯 `Q11/Q12`、履约与异议留痕 `Q14–Q16` 与双轨分账防重 `Q17–Q19`），又能与真实系统的 27 张 PostgreSQL 数据表及 191 个字段保持严格一致。

## 5.1 概念数据模型

系统的数据对象源于八类现实业务单据与台账：**服务目录价目表**、**劳务可接单空档表**、**临时预约需求单**、**自动派单与退单记录**、**长期合同与周期条款表**、**上门履约工单与实绩凭证**、**异常与裁决案卷**以及**双轨费用结算台账**。在对这些单据进行概念抽象时，需严格区分“长期存在的业务主体”“一次具体服务需求”“一次履约尝试”与“事后核验事实”，避免将不同生命周期的概念压缩进同一实体：

1. **需求与指派分离（回应 `Q08`）**：一张临时预约单记录老人对某日期与时间窗口的服务组合需求（日期、起止时间属于整张预约，项目分钟与锁定单价随明细行变化）；而派单指派记录系统为满足该预约所做的一次人员安排尝试。当劳务人员在开工前退单时，原指派结束并归档为退单历史，但老人的预约需求依然成立，可触发排除原劳务的二次重派。若将 `worker_id` 直接作为预约实体的单值属性，则无法保留退单轨迹，也无法在重派时排除历史退单人。
2. **合同、条款版本与单次发生项分离（回应 `Q09–Q12`）**：长期合同描述老人与固定劳务人员在有限起止日期内的持续合作契约；合同期间可能经历改约（调整星期、时段、项目或月薪），因此必须将不可变的**周期计划版本**独立建档，按生效日期区间划分历史与未来；再将有效版本按自然日历展开为逐日**合同发生项**，使每一次周期上门获得与临时指派等价的独立日程与履约锚点。
3. **双轨汇流于两大核心枢纽（回应 `Q07/Q10/Q14`）**：临时预约的“派单指派”与长期合同的“合同发生项”是两类互斥的上门来源，但在执行层共同汇入两个系统级共享实体——其一是**时间窗口占用**，对老人与劳务双方在统一时间轴上实施排他保护；其二是**统一履约工单**，使双轨服务共用同一套现场服务码核验、签到签退、老人确认、异常处理与服务评价机制。
4. **认证凭证与业务资料分离（回应 `Q02/Q13`）**：三方共用的账号主表维护身份与启用状态，老人与劳务的专属业务档案按角色分表扩展，而密码哈希保存在独立的凭证实体中，防止普通业务查询误读敏感凭证。

基于上述业务抽象，系统在概念层提炼出 16 个核心业务实体，采用信息工程（IE）乌鸦脚（Crow's Foot）表示法标明实体间基数（`1:1`、`1:N`、`M:N`）与可选性（必选竖线、可选圆圈），并突出“时间窗口占用”与“统一履约工单”两大双轨汇聚枢纽（见图5-1）。

![图5-1 上门服务概念数据模型（IE 乌鸦脚表示法）](../assets/research/5-1.png)

## 5.2 基于键的数据模型

将概念数据模型向逻辑关系模型转化时，需要完成四类关键推导：识别主候选键、分解多对多联系、落实角色边界引用以及界定跨模块逻辑引用边界。

1. **多对多联系分解为 6 张关联实体**：概念层中的 6 组多对多或复合子项关系均被分解为具有复合主键的关联表——`m1_worker_skill(worker_id, service_id)` 表达劳务人员技能集合；`m2_reservation_service(reservation_id, service_id)` 记录临时预约的组合项目与锁定时薪；`m3_work_order_service(order_id, service_id)` 冻结工单生成时的上门服务内容快照；`m4_recurring_plan_weekday(plan_id, weekday)` 记录周频合同的上门星期集合；`m4_contract_service(plan_id, service_id)` 记录合同版本约定的组合项目时长；`m4_confirmation(change_id, actor_id)` 记录老人与劳务双方对同一合同变更请求的独立确认凭据。
2. **复合主键与角色防越界外键**：为从数据库层杜绝“管理员账号被关联为老人档案”或“老人账号被挂接劳务技能”的角色错配，`m1_user` 建立候选唯一键 `(user_id, role)`，`m1_elder_profile` 与 `m1_worker_profile` 分别以常量校验列 `user_role='ELDER'`、`user_role='WORKER'` 与 `user_id` 联合引用 `m1_user(user_id, role)`。同理，`m4_change` 与 `m4_occurrence` 均以 `(contract_id, plan_id)` 联合引用 `m4_recurring_plan(contract_id, plan_id)`，防止将甲合同的计划版本误绑到乙合同。
3. **跨轨防重联合键与自引用链**：`m3_work_order` 以 `(source_type, visit_id)` 为联合唯一键（临时单取 `assignment_id`，合同单取 `visit_id`），同时以 `idempotency_key = source_type || ':' || visit_id` 保障幂等建单；`m2_time_window_slot` 以 `(source_type, visit_id, owner_role)` 为联合唯一键，确保同一次上门对老人与劳务各建一条精确占用记录；`m4_service_contract` 通过自引用外键 `renewed_from -> m4_service_contract(contract_id)` 表达续约前后两份合同的继承关系。
4. **模块内物理外键与跨模块逻辑引用**：遵循第八章模块化单体的“单写手分表隔离”原则，同一业务模块内部采用严格的数据库物理外键（图中实线）；跨模块之间的关联（如派单模块引用平台模块的用户与项目编号、履约模块引用派单或合同的上门标识、合同模块关联履约工单号）采用只读契约校验的逻辑引用（图中虚线），避免数据库级外键锁耦合破坏模块演进边界。

经完整键推导与联系分解，系统由 16 个概念实体展开为 27 张逻辑实体表（见图5-2）。

![图5-2 基于键的逻辑数据模型（全 27 表主键、外键与跨模块引用）](../assets/research/5-2.png)

## 5.3 完整属性数据模型与规范化分析

在基于键的模型基础上，进一步补全全部 27 张表的 191 个属性字段、SQL 数据类型、主键/外键/唯一键标记、PostgreSQL 范围排他约束（`EXCLUDE USING gist`）以及部分唯一索引（Partial Unique Index），按四个业务模块分别呈现完整属性实体关系图（见图5-3至图5-6）。全表统一采用定长业务编号（`VARCHAR(32)`）、精确时间窗口（`DATE` + 整分钟 `TIME`，拒绝秒级偏移与跨午夜区间）、带时区事实时间戳（`TIMESTAMPTZ`）以及定点小数金额（`NUMERIC(10,2)`），杜绝浮点数累计误差。

### 5.3.1 身份与服务域完整属性模型（M1，6 表 27 字段）

身份与服务域管理三类用户账号、角色档案、认证凭证、服务目录与劳务技能。凭证表 `sys_user_credential` 与账号主表 `m1_user` 实行 `1:1` 分离并配置级联删除；老人档案与劳务档案均通过复合外键强制绑定各自角色；技能表连接劳务档案与服务目录（见图5-3）。

![图5-3 身份与服务域完整属性数据模型（M1，6 表 27 字段）](../assets/research/5-3.png)

### 5.3.2 预约、派单与时间资源域完整属性模型（M2，6 表 51 字段）

派单与资源域管理劳务单日空档、临时预约主单及服务明细、派单指派历史、双轨共享时间窗口占用以及按次结算账单。`m2_availability` 与 `m2_time_window_slot` 均引入 PostgreSQL `btree_gist` 扩展的左闭右开时间范围排他约束；`m2_assignment` 通过部分唯一索引保证同一预约同时至多只有一条有效（`ACTIVE`/`FINISHED`）指派，并通过 `UNIQUE(reservation_id, worker_id)` 防止已退单的同一劳务在同预约中被重复分派（见图5-4）。

![图5-4 预约、派单与时间资源域完整属性数据模型（M2，6 表 51 字段）](../assets/research/5-4.png)

### 5.3.3 统一上门履约与异常域完整属性模型（M3，6 表 49 字段）

履约域围绕 `m3_work_order` 汇集双轨上门任务，以 `m3_work_order_service` 冻结服务内容快照，以 `1:1` 的 `m3_fulfillment_record` 记录真实签到、签退与确认时刻，以仅追加的 `m3_transition` 留存全过程状态迁移审计，以 `m3_exception` 承接异常上报与平台裁决（部分唯一索引限制每张工单至多存在一条未结案异常），以 `1:1` 的 `m3_rating` 保存完工后唯一评价（见图5-5）。

![图5-5 统一上门履约与异常域完整属性数据模型（M3，6 表 49 字段）](../assets/research/5-5.png)

### 5.3.4 长期合同与周期薪资域完整属性模型（M4，9 表 64 字段）

合同与薪资域完整覆盖长期合同签约、条款版本迭代、双方变更确认、单次发生项展开、自然月薪资归集与人工复核调整。`m4_recurring_plan` 通过日期范围排他约束保证同一合同在任一日期至多只有一条 `EFFECTIVE` 版本；`m4_change` 通过部分唯一索引确保同一合同同时至多存在一条待双方确认的 `PENDING` 变更；`m4_occurrence` 以 `(contract_id, service_date)` 非取消唯一索引防止同日重复排班；`m4_period_settlement` 与 `m4_adjustment` 协同实现“保留原额、差异数组留痕、人工复核可回查”（见图5-6）。

![图5-6 长期合同与周期薪资域完整属性数据模型（M4，9 表 64 字段）](../assets/research/5-6.png)

### 5.3.5 规范化程度与合理冗余分析

对全部 27 张表进行函数依赖与范式检验，除以下两类经过论证的受控冗余外，所有表均满足第三范式（3NF）乃至 Boyce-Codd 范式（BCNF）：

1. **受控历史快照冗余（有意保留）**：`m2_reservation_service.hourly_rate` 冗余保存下单瞬间的服务时薪，`m3_work_order_service.service_name` 冗余保存派单瞬间的服务名称，`m2_once_settlement` 与 `m4_period_settlement` 冗余保存 `elder_id`、`worker_id` 及基准金额（`quoted_amount`/`base_amount`）。其业务依据在于历史订单、履约凭证与账单属于不可随基础目录变更而漂移的交易事实——当管理员后续调价或改名时，既有预约与账单不得被联动篡改。
2. **尚未联动同步的展示摘要冗余（已知缺口）**：`m1_worker_profile` 保留了 `rating`（平均星级）与 `completed_orders`（历史完单数）两个统计冗余字段，原意用于前端展示加速。但代码实查表明，当前评价提交仅写入 `m3_rating`，尚未反向回写更新 `m1_worker_profile` 的这两个统计字段；自动派单排序已直接实时查询 `m3_rating` 与 `m3_work_order`，因此该缺口不影响派单正确性，但会导致劳务资料卡展示统计滞后，已在第九章与不一致台账中如实披露。

## 5.4 实体定义与核心约束说明

为便于不阅读源码的读者直接掌握每张表的结构、键值与完整性规则，表5-1至表5-4按四个业务域汇总全部 27 张表的核心字段类型、键值索引与关键数据库约束；全部 191 个字段的逐列 SQL 类型、非空默认值与约束明细收录于**附录 B**。

**表5-1 身份与服务域实体定义（M1，6 张表）**

| 实体表名 | 业务含义 | 核心字段与类型摘要 | 主键 / 物理外键与索引 | 核心完整性约束 |
| --- | --- | --- | --- | --- |
| `m1_user` | 三端共用账号主表 | `user_id VARCHAR(32)`，`role VARCHAR(8)`，`name VARCHAR(64)`，`phone VARCHAR(32)`，`status VARCHAR(8)` | PK: `user_id`；UK: `(phone)`、`(user_id, role)`；IX: `(role, status)` | `role IN (ELDER, WORKER, ADMIN)`；`status IN (ACTIVE, PAUSED)` |
| `m1_elder_profile` | 老人专属档案 | `user_id VARCHAR(32)`，`user_role VARCHAR(8)`，`age SMALLINT`，`address VARCHAR(255)`，`emergency_note TEXT` | PK: `user_id`；FK: `(user_id, user_role) -> m1_user(user_id, role)` | `user_role = 'ELDER'`；`age >= 0` |
| `m1_worker_profile` | 劳务展示档案 | `user_id VARCHAR(32)`，`user_role VARCHAR(8)`，`rating NUMERIC(3,2)`，`completed_orders INT`，`available_summary TEXT` | PK: `user_id`；FK: `(user_id, user_role) -> m1_user(user_id, role)` | `user_role = 'WORKER'`；`rating BETWEEN 1 AND 5`；`completed_orders >= 0` |
| `m1_service_item` | 线上服务目录 | `service_id VARCHAR(32)`，`category VARCHAR(32)`，`name VARCHAR(64)`，`default_duration_min INT`，`hourly_rate NUMERIC(10,2)`，`is_active BOOLEAN`，`description TEXT` | PK: `service_id`；IX: `(is_active, category)` | 4 个固定分类校验；`default_duration_min > 0`；`hourly_rate >= 0` |
| `m1_worker_skill` | 劳务技能关联表 | `worker_id VARCHAR(32)`，`service_id VARCHAR(32)` | PK: `(worker_id, service_id)`；FK: 分别引用 `m1_worker_profile`、`m1_service_item`；IX: `(service_id, worker_id)` | 组合主键防重复申报技能 |
| `sys_user_credential` | 独立认证凭证表 | `user_id VARCHAR(32)`，`password_hash VARCHAR(100)`，`updated_at TIMESTAMPTZ` | PK/FK: `user_id -> m1_user(user_id) ON DELETE CASCADE` | 与业务资料物理隔离，仅认证服务读取 |

**表5-2 预约、派单与时间资源域实体定义（M2，6 张表）**

| 实体表名 | 业务含义 | 核心字段与类型摘要 | 主键 / 物理外键与索引 | 核心完整性约束 |
| --- | --- | --- | --- | --- |
| `m2_availability` | 劳务单日可接单空档 | `availability_id VARCHAR(32)`，`worker_id VARCHAR(32)`，`service_date DATE`，`start_time TIME`，`end_time TIME` | PK: `availability_id` | 整分钟且 `start_time < end_time < 24:00`；`EXCLUDE USING gist` 防同一劳务空档重叠 |
| `m2_reservation` | 老人临时预约主单 | `reservation_id`，`elder_id`，`request_id`，`status`，`note TEXT`，`service_date DATE`，`start_time/end_time TIME`，`created_at` | PK: `reservation_id`；UK: `(elder_id, request_id)`；IX: `(elder_id, service_date)` | 5 种预约状态枚举；幂等请求防重；整分钟有效窗校验 |
| `m2_reservation_service` | 预约项目明细与报价快照 | `reservation_id`，`service_id`，`minutes INT`，`hourly_rate NUMERIC(10,2)` | PK: `(reservation_id, service_id)`；FK: `reservation_id -> m2_reservation` | `minutes BETWEEN 1 AND 1439`；`hourly_rate >= 0`；锁定时薪防目录改价漂移 |
| `m2_assignment` | 自动派单与退单留痕记录 | `assignment_id`，`reservation_id`，`worker_id`，`score NUMERIC(6,3)`，`reason TEXT`，`status`，`order_id`，`created_at/ended_at`，`end_reason` | PK: `assignment_id`；FK: `reservation_id -> m2_reservation`；UK: `(reservation_id, worker_id)`、`(order_id)`；部分 UK: `reservation_id WHERE status IN (ACTIVE, FINISHED)` | `score BETWEEN 0 AND 100`；4 种指派态；防同人重派、防双活指派 |
| `m2_time_window_slot` | 双轨共享时间窗口占用表 | `slot_id`，`owner_id`，`owner_role`，`source_type`，`source_id`，`visit_id`，`status`，`service_date`，`start_time/end_time` | PK: `slot_id`；UK: `(source_type, visit_id, owner_role)`；IX: `(source_type, source_id, service_date)` | `EXCLUDE USING gist (owner_id WITH =, tsrange('[)') WITH &&) WHERE (status='LOCKED')` |
| `m2_once_settlement` | 按次服务结算账单（M2 独写） | `settlement_id`，`order_id`，`assignment_id`，`elder_id`，`worker_id`，`period_label`，`quoted_amount/amount NUMERIC(10,2)`，`status`，`reviewer_id/review_note/reviewed_at` | PK: `settlement_id`；FK: `assignment_id -> m2_assignment`；UK: `(order_id)`、`(assignment_id)` | `elder_id <> worker_id`；非 `ADJUSTED` 时 `amount = quoted_amount`；调整时须具经办人、理由与时间 |

**表5-3 统一上门履约与异常域实体定义（M3，6 张表）**

| 实体表名 | 业务含义 | 核心字段与类型摘要 | 主键 / 物理外键与索引 | 核心完整性约束 |
| --- | --- | --- | --- | --- |
| `m3_work_order` | 双轨统一上门履约工单 | `order_id`，`source_type`，`source_id`，`visit_id`，`plan_id`，`idempotency_key`，`payload_hash CHAR(64)`，`status`，`code_digest/code_expires_at/failed_attempts`，`elder_id/worker_id`，`service_date/start_time/end_time` | PK: `order_id`；UK: `(idempotency_key)`、`(source_type, visit_id)`；部分 UK: `source_id WHERE RESERVATION AND status<>CANCELLED`；IX: 按劳务/老人/来源建索引 | 7 种工单状态；`CONTRACT` 必有 `plan_id`；非 `PENDING_VISIT` 时必须清空 `code_digest`；`elder_id <> worker_id` |
| `m3_work_order_service` | 工单服务项目快照 | `order_id`，`service_id`，`minutes INT`，`service_name TEXT` | PK: `(order_id, service_id)`；FK: `order_id -> m3_work_order` | `minutes BETWEEN 1 AND 1439`；冻结项目名称 |
| `m3_fulfillment_record` | 工单 1:1 履约实绩凭证 | `record_id`，`order_id`，`checkin_at/checkout_at/confirmed_at TIMESTAMPTZ`，`actual_minutes INT`，`summary TEXT` | PK: `record_id`；FK/UK: `order_id -> m3_work_order` | `checkout_at >= checkin_at` 且实做说明非空；`actual_minutes = floor((checkout-checkin)/60)`；`confirmed_at >= checkout_at` |
| `m3_transition` | 工单状态迁移审计日志 | `event_id`，`order_id`，`from_status/to_status`，`actor_id`，`reason TEXT`，`created_at` | PK: `event_id`；FK: `order_id -> m3_work_order`；IX: `(order_id, created_at)` | 仅追加写入，禁止篡改历史状态变迁 |
| `m3_exception` | 履约异常事实与裁决案卷 | `case_id`，`order_id`，`kind`，`reported_by`，`reason`，`decision`，`reviewer_id`，`review_note`，`reviewed_at` | PK: `case_id`；FK: `order_id -> m3_work_order`；部分 UK: `order_id WHERE decision IS NULL` | 6 类异常枚举；2 类裁决枚举；裁决四字段全空或全满（`num_nonnulls IN (0,4)`） |
| `m3_rating` | 完工后唯一服务评价 | `order_id`，`rating SMALLINT`，`comment TEXT`，`created_at` | PK/FK: `order_id -> m3_work_order` | `rating BETWEEN 1 AND 5`；每单限评一次 |

**表5-4 长期合同与周期薪资域实体定义（M4，9 张表）**

| 实体表名 | 业务含义 | 核心字段与类型摘要 | 主键 / 物理外键与索引 | 核心完整性约束 |
| --- | --- | --- | --- | --- |
| `m4_service_contract` | 固定双方有限期长期合同主表 | `contract_id`，`elder_id/worker_id/initiator_id`，`request_id`，`status`，`start_date/end_date`，`renewed_from`，`created_at` | PK: `contract_id`；**自引用 FK**: `renewed_from -> m4_service_contract(contract_id)`（追溯续约前序合同）；UK: `(initiator_id, request_id)`；IX: `(worker_id, elder_id, status)` | 6 种合同状态；`elder_id <> worker_id`；发起方必为双方之一；`end_date >= start_date` |
| `m4_recurring_plan` | 不可变周期条款与排班版本表 | `plan_id`，`contract_id`，`version_no INT`，`frequency`，`month_day`，`start_time/end_time`，`effective_from/to`，`status`，`monthly_salary NUMERIC(10,2)` | PK: `plan_id`；FK: `contract_id -> m4_service_contract`；UK: `(contract_id, version_no)`、`(contract_id, plan_id)` | `MONTHLY` 与 `month_day` 同空同满；`EXCLUDE USING gist` 防同合同有效版本日期交叠 |
| `m4_recurring_plan_weekday` | 周频合同上门星期集合 | `plan_id`，`weekday INT` | PK: `(plan_id, weekday)`；FK: `plan_id -> m4_recurring_plan` | `weekday BETWEEN 1 AND 7` |
| `m4_contract_service` | 合同版本组合服务时长 | `plan_id`，`service_id`，`minutes INT` | PK: `(plan_id, service_id)`；FK: `plan_id -> m4_recurring_plan` | `minutes BETWEEN 1 AND 1439` |
| `m4_change` | 双方协商变更请求表 | `change_id`，`contract_id`，`plan_id`，`kind`，`effective_date`，`proposer_id`，`reason`，`status`，`created_at` | PK: `change_id`；FK: `(contract_id, plan_id) -> m4_recurring_plan`；部分 UK: `contract_id WHERE status='PENDING'` | 6 类变更（`SIGN/AMEND/PAUSE/RESUME/LEAVE/TERMINATE`）；同合同同时仅一条待确认变更 |
| `m4_confirmation` | 双方确认凭据表 | `change_id`，`actor_id`，`approved BOOLEAN`，`created_at` | PK: `(change_id, actor_id)`；FK: `change_id -> m4_change` | 每方对单次变更仅可留存一条确认/拒绝记录 |
| `m4_occurrence` | 合同全期展开单次发生项 | `visit_id`，`contract_id`，`plan_id`，`service_date`，`status`，`order_id` | PK: `visit_id`；FK: `(contract_id, plan_id) -> m4_recurring_plan`；UK: `(order_id)`、`(plan_id, service_date)`；部分 UK: `(contract_id, service_date) WHERE status<>CANCELLED` | 3 种发生项状态；同合同同日最多一条有效上门 |
| `m4_period_settlement` | 自然月周期固定薪资账单 | `settlement_id`，`contract_id`，`elder_id/worker_id`，`period_label`，`period_start/end`，`base_amount/amount`，`status`，`differences JSONB` | PK: `settlement_id`；FK: `contract_id -> m4_service_contract`；UK: `(contract_id, period_start, period_end)` | `period_start` 必为月初 1 日且跨度恰为 1 个自然月；`differences` 必为 JSON 数组；非 `ADJUSTED` 时 `amount = base_amount` |
| `m4_adjustment` | 异常月薪人工复核台账 | `adjustment_id`，`settlement_id`，`reviewer_id`，`reason`，`old_amount/new_amount NUMERIC(10,2)`，`created_at` | PK: `adjustment_id`；FK: `settlement_id -> m4_period_settlement` | `trim(reason)` 非空；无论是否改额均保留完整原额、新额、理由与经办人 |

## 5.5 模型场景走查与跨层完整性核对

静态表结构必须接受真实业务情境与反例的穿透检验，以验证“数据库硬约束”与“应用层业务校验”是否形成互补而非真空：

1. **边界相接与 1 分钟冲突走查（`S05`）**：若某劳务在周一 `[09:00, 11:00)` 已被合同锁定，新预约申请 `[10:59, 12:00)` 时，两个左闭右开区间存在 1 分钟交集，`m2_time_window_slot` 的 `EXCLUDE USING gist` 直接拦截；而申请 `[11:00, 12:00)` 时交集为空，数据库允许排入。该走查同时暴露了模型的已知业务边界：当前仅约束时间不重叠，未对跨户通勤缓冲时间建模，在紧密衔接排班下存在现场迟到风险。
2. **退单重派与请假保留走查（`S07/S11`）**：退单时系统将旧 `m2_assignment` 置为 `RETURNED` 并释放其对应的两条 `m2_time_window_slot`，保留 `m2_reservation` 主单后触发重派，`UNIQUE(reservation_id, worker_id)` 配合查询条件自然排除原退单劳务；长期合同在已批准 `LEAVE` 变更后再次发起 `AMEND` 改约时，应用层在新版本展开未来发生项前读取既有已批准请假日期并跳过回填，避免已请假日被重新建单。
3. **异常裁决与双轨账目复核走查（`S17–S19`）**：若管理员裁决终止工单，`m3_exception` 写入四项完整裁决字段、`m3_work_order` 进入 `TERMINATED`，并跨模块将 `m2_time_window_slot` 对应记录置为 `RELEASED`；若临时按次账单触发重复扫描，`m2_once_settlement` 的 `order_id` 与 `assignment_id` 双唯一约束保证账目不翻倍；若合同月薪 ¥2800 经复核调整为 ¥2600，`m4_period_settlement` 保留 `base_amount=2800` 与异常 `differences` 数组，更新 `amount=2600` 与 `status='ADJUSTED'`，并在 `m4_adjustment` 追加完整审计轨迹。

表5-5 总结了典型违规反例对应的防线层级与当前仍未由数据层覆盖的边界缺口。

**表5-5 关键业务规则与跨层完整性核对表**

| 业务反例 | 潜在后果 | 数据库层防线 | 应用层防线与已知边界 |
| --- | --- | --- | --- |
| 管理员账号挂接老人档案 | 越过角色边界 | `m1_elder_profile` 复合外键 `(user_id, 'ELDER') -> m1_user(user_id, role)` | 登录拦截 + 角色注解；双层闭合 |
| 同一预约重复添加相同服务 | 时长与报价翻倍 | `m2_reservation_service` 复合主键 `(reservation_id, service_id)` | 提交前汇总核对总分钟等于窗口长度 |
| 同一人两项有效安排区间重叠 | 同一时刻分身两处 | `m2_time_window_slot` 条件 GiST 排他索引（`WHERE status='LOCKED'`） | 派单/签约前预筛；**缺口**：不预留跨户通勤时间 |
| 同一上门任务重复创建工单 | 重复核验与重复入账 | `m3_work_order` `UNIQUE(source_type, visit_id)` 与 `UNIQUE(idempotency_key)` | 同参数幂等返回原单，不同载荷 hash 拒单（409） |
| 同一合同两版有效条款日期重叠 | 某日适用条款与月薪歧义 | `m4_recurring_plan` 条件 GiST 日期范围排他索引（`WHERE status='EFFECTIVE'`） | 变更生效日拦截既有生效期边界 |
| 未授权劳务读取他人上门住址 | 老人隐私与人身安全泄露 | 业务层无物理限制，依赖逻辑授权 | 逐单核验当前指派、日期与状态；**缺口**：停用后登出前存在窗口边界 |
| 同一按次工单重复触发结算 | 按次账目金额翻倍 | `m2_once_settlement` `order_id`、`assignment_id` 双唯一约束 | 扫描前判重；**缺口**：同额复核留痕弱于 M4 `m4_adjustment` |
| 取消预约与劳务退单并发提交 | 事务失败回滚 | 数据库死锁检测主动中断一方 | **缺口**：两条路径对预约与指派加锁顺序相反，高并发可能触发死锁 |
