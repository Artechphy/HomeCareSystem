# 附录

本附录作为正文第四、五、六章的规范性支撑材料，完整收录：（1）三项扩展核心用例详细规约（附录 A）；（2）全部 27 张 PostgreSQL 数据表 191 个字段的逐列数据字典（附录 B，直接对照系统建表 SQL 核对生成）；（3）全部 25 项基本事件处理的完整读写对账表（附录 C）。

## 附录 A：扩展核心用例详细规约

正文第四章已给出 5 项最高优先级核心用例（`UC-08`、`UC-11`、`UC-13`、`UC-19/20`、`UC-24`）的完整规约。本附录补充其余 3 项关键业务用例的同标准规约，以完整覆盖长期合同变更、完工确认评价与异常月薪复核三条主链路。

**附表A-1 用例规约：UC-15/16 长期合同协商变更（请假、改约、暂停、恢复与解约）**

| 规约要素 | 内容说明 |
| --- | --- |
| 用例编号与名称 | `UC-15/16` 发起长期合同变更并完成双方确认生效 |
| 主要参与者 | 提议方（老人或劳务人员） |
| 相关参与者 | 确认方（合同另一方） |
| 关联研究问题 | `Q11`（合同期内请假、暂停、改约与解约）、`Q12`（变动不影响历史并约束未来） |
| 触发条件 | 生效或暂停状态的合同双方之一发起 `LEAVE`、`AMEND`、`PAUSE`、`RESUME` 或 `TERMINATE` 请求 |
| 前置条件 | 1. 合同处于允许该变更的状态（如 `ACTIVE` 或 `PAUSED`）；2. 同一合同当前不存在未决 `PENDING` 变更（`uk_m4_pending`）；3. 提议方填写非空变更理由与合法生效日期 |
| 后置条件 | 另一方确认后，新条款或状态按生效日生效；历史已完成与已取消记录保持不变；受影响的未来发生项、时间锁与工单同步更新或释放 |
| 基本事件流 | 1. 提议方选择变更类型、生效日期与说明（`AMEND` 须附新周期条款与月薪）；2. 系统校验无在途待审变更及条款格式，写入 `m4_change(PENDING)` 与提议方确认记录；3. 另一方审阅变更预览并提交同意；4. 系统写入对方 `m4_confirmation(approved=true)`；5. 对立即生效或未来窗口内的受影响安排：单日 `LEAVE` 取消该日发生项/工单并释放双锁；`AMEND` 冻结旧条款版本，跳过既有已批准请假日，对未来新周期执行全期冲突检测并原子替换双锁与工单；`TERMINATE` 释放未来排班并置合同终止 |
| 备选事件流 | 3a. 另一方拒绝变更：写 `approved=false`，将 `m4_change` 置 `REJECTED`，原合同与既有排班丝毫不受影响。<br>5a. 变更生效日在未来：先标记变更 `ACCEPTED`，待到达生效日由日维护任务 `3.5` 执行落地 |
| 异常事件流 | 2a. 同一合同已存在未决变更：拦截并返回冲突提示。<br>5b. `AMEND` 或 `RESUME` 未来任一日存在时间冲突：整批事务回滚，拒绝生效。<br>5c. 当日存在进行中或争议中工单时发起当日解约：受现有在途保护规则拦截（见第九章已知边界） |
| 核心业务规则 | `BR-10` 变更单并发保护与生效日分界；`BR-11` 保留已批准请假日不被后续 `AMEND` 覆盖；单次跨日换日补排当前无独立能力，不混充为已实现 |


**附表A-2 用例规约：UC-21/22 老人确认服务完成与提交服务评价**

| 规约要素 | 内容说明 |
| --- | --- |
| 用例编号与名称 | `UC-21/22` 确认服务完成并提交每单唯一服务评价 |
| 主要参与者 | 老人 |
| 相关参与者 | 劳务人员（查看评价结果）、系统内部状态事件 `6.1`（临时单触发入账） |
| 关联研究问题 | `Q16`（服务完成由谁确认）、`Q17`（完工凭证作为结算依据） |
| 触发条件 | 劳务人员完成合规签退、工单进入 `PENDING_CONFIRM` 后，老人核对现场服务成果 |
| 前置条件 | 1. 老人已登录且为该工单归属老人；2. 确认阶段工单状态为 `PENDING_CONFIRM`；3. 评价阶段工单状态为 `COMPLETED` 且 `m3_rating` 尚无该工单记录 |
| 后置条件 | 工单迁移为 `COMPLETED`，记录 `confirmed_at` 与状态迁移日志；临时单同步触发 `6.1` 幂等入账；提交评价后写入 `m3_rating`（1–5 星与评语） |
| 基本事件流 | 1. 老人打开“我的日程”待确认工单，核对签到/签退时刻、实际分钟与劳务实做说明；2. 老人点击确认服务完成；3. 系统校验归属与状态，更新 `m3_fulfillment_record.confirmed_at` 并将 `m3_work_order` 置 `COMPLETED`，追加 `m3_transition` 日志；4. 若为临时预约单，触发按次账单归集并回写指派 `FINISHED`；5. 老人填写 1–5 星评分及可选文字评语并提交；6. 系统写入 `m3_rating` 并返回评价结果 |
| 备选事件流 | 2a. 老人发现漏项或质量争议：不点击确认，改为发起 `UC-23` 履约异议，工单转入 `EXCEPTION` 挂起待平台裁决 |
| 异常事件流 | 2b. 工单尚在 `IN_SERVICE` 或已处于 `EXCEPTION`：系统拒绝直接确认。<br>6a. 对已评价工单重复提交评价：`m3_rating` 主键 `order_id` 拦截重复评价 |
| 核心业务规则 | `BR-14` 确认与签退分离，劳务不可代老人确认；`BR-15` 每单限评一次，真实评分实时参与后续自动派单计算（注：`m1_worker_profile` 展示摘要字段当前未同步刷新） |


**附表A-3 用例规约：UC-27 管理员人工复核异常月度薪资（及按次异常账单）**

| 规约要素 | 内容说明 |
| --- | --- |
| 用例编号与名称 | `UC-27` 复核异常周期薪资或异常按次账单并留存调整台账 |
| 主要参与者 | 平台管理员 |
| 相关参与者 | 老人、劳务人员（在对账页查看复核结果与理由） |
| 关联研究问题 | `Q18`（履约异常发生时费用如何复核调整）、`Q19`（双轨账目准确且防重） |
| 触发条件 | 自然月结产生含履约差异的 `PENDING` 周期薪资账单（或含异常的按次待复核账单） |
| 前置条件 | 1. 管理员已登录且具备 `ADMIN` 角色；2. 目标账单处于待复核状态；3. 关联合同/工单的全部当月异常案卷已结案（无敞口 `EXCEPTION`） |
| 后置条件 | 账单保留原合同基准月薪 `base_amount`（或报价原额）与差异数组，更新实结金额 `amount` 与最终状态（`ADJUSTED` 或 `RECORDED`），在 `m4_adjustment` 写入完整原额、新额、非空理由与经办管理员 |
| 基本事件流 | 1. 管理员进入平台账务复核页，筛选 `PENDING` 状态异常账单；2. 系统展示合同原月薪（如 ¥2800）、当月 4 次上门实绩及差异数组（含异常类型、裁决结果）；3. 管理员核实依据后输入复核实结金额（如 ¥2600）及具体复核理由；4. 系统校验无未决异常、金额非负且理由非空；5. 系统在单事务内更新 `m4_period_settlement` 并追加 `m4_adjustment` 记录；6. 老人与劳务在各自对账端实时看到原额、实结额、差额与理由 |
| 备选事件流 | 3a. 管理员核查后认定按原额（¥2800）发放：周期薪资路径仍写入 `m4_adjustment(old=2800, new=2800, reason=...)` 并将账单置 `RECORDED`，保留完整审计记录 |
| 异常事件流 | 4a. 合同当月仍有未结案 `m3_exception`：系统拒绝提前复核结案，提示先完成 `UC-24` 异常裁决。<br>4b. 复核金额为负或复核理由为空白：数据库与校验层拒绝提交 |
| 核心业务规则 | `BR-18` 异常月薪严禁系统按次数硬性均摊扣款；`BR-19` 周期账单无论改额与否均留痕（已知缺口：按次账单同额复核的审计留痕弱于周期账单，见第九章披露） |


## 附录 B：全系统 27 张数据表 191 字段完整 SQL 数据字典

本附录直接核对项目真实数据库建表脚本整理而成，完整覆盖全部 4 个模块、27 张表、191 个字段的精确 SQL 类型、空值约束、键标记与业务说明。

### M1 身份与服务域（platform）

**附表B-1 `m1_user` 字段定义（共 5 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `user_id` | `VARCHAR(32)` | NOT NULL | PK | 用户唯一业务编号 |
| 2 | `role` | `VARCHAR(8)` | NOT NULL | — | 用户角色（ELDER/WORKER/ADMIN） |
| 3 | `name` | `VARCHAR(64)` | NOT NULL | — | 实名姓名 |
| 4 | `phone` | `VARCHAR(32)` | NOT NULL | — | 唯一联系电话 |
| 5 | `status` | `VARCHAR(8)` | NOT NULL | 默认 'ACTIVE' | 业务状态枚举 |

表级约束：`CONSTRAINT pk_m1_user PRIMARY KEY (user_id)`；`CONSTRAINT uk_m1_user_phone UNIQUE (phone)`；`CONSTRAINT uk_m1_user_id_role UNIQUE (user_id, role)`；`CONSTRAINT ck_m1_user_role CHECK (role IN ('ELDER', 'WORKER', 'ADMIN'))`；`CONSTRAINT ck_m1_user_status CHECK (status IN ('ACTIVE', 'PAUSED'))`

**附表B-2 `m1_elder_profile` 字段定义（共 5 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `user_id` | `VARCHAR(32)` | NOT NULL | PK | 用户唯一业务编号 |
| 2 | `user_role` | `VARCHAR(8)` | NOT NULL | 默认 'ELDER' | 角色防越界常量校验列 |
| 3 | `age` | `SMALLINT` | 可空 | — | 老人年龄 |
| 4 | `address` | `VARCHAR(255)` | 可空 | — | 老人上门详细地址 |
| 5 | `emergency_note` | `TEXT` | 可空 | — | 紧急联系人与照护备注 |

表级约束：`CONSTRAINT pk_m1_elder_profile PRIMARY KEY (user_id)`；`CONSTRAINT fk_m1_elder_user FOREIGN KEY (user_id, user_role) REFERENCES m1_user (user_id, role)`；`CONSTRAINT ck_m1_elder_role CHECK (user_role = 'ELDER')`；`CONSTRAINT ck_m1_elder_age CHECK (age >= 0)`

**附表B-3 `m1_worker_profile` 字段定义（共 5 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `user_id` | `VARCHAR(32)` | NOT NULL | PK | 用户唯一业务编号 |
| 2 | `user_role` | `VARCHAR(8)` | NOT NULL | 默认 'WORKER' | 角色防越界常量校验列 |
| 3 | `rating` | `NUMERIC(3,2)` | 可空 | — | 星级评分（1–5） |
| 4 | `completed_orders` | `INTEGER` | 可空 | — | 展示摘要完单数（已知未联动回写） |
| 5 | `available_summary` | `TEXT` | 可空 | — | 劳务档案简介与可接单摘要文本 |

表级约束：`CONSTRAINT pk_m1_worker_profile PRIMARY KEY (user_id)`；`CONSTRAINT fk_m1_worker_user FOREIGN KEY (user_id, user_role) REFERENCES m1_user (user_id, role)`；`CONSTRAINT ck_m1_worker_role CHECK (user_role = 'WORKER')`；`CONSTRAINT ck_m1_worker_rating CHECK (rating BETWEEN 1 AND 5)`；`CONSTRAINT ck_m1_worker_completed CHECK (completed_orders >= 0)`

**附表B-4 `m1_service_item` 字段定义（共 7 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `service_id` | `VARCHAR(32)` | NOT NULL | PK | 服务项目唯一编号 |
| 2 | `category` | `VARCHAR(32)` | NOT NULL | — | 四大固定服务分类 |
| 3 | `name` | `VARCHAR(64)` | NOT NULL | — | 服务项目名称 |
| 4 | `default_duration_min` | `INTEGER` | NOT NULL | — | 默认建议时长（分钟） |
| 5 | `hourly_rate` | `NUMERIC(10,2)` | NOT NULL | — | 服务时薪（元/小时，定点小数） |
| 6 | `is_active` | `BOOLEAN` | NOT NULL | 默认 TRUE | 上架在售标志 |
| 7 | `description` | `TEXT` | NOT NULL | — | 服务项目范围说明 |

表级约束：`CONSTRAINT pk_m1_service_item PRIMARY KEY (service_id)`；`CONSTRAINT ck_m1_service_category CHECK (category IN ('保洁整理', '衣物洗护', '居家做饭', '日常协助'))`；`CONSTRAINT ck_m1_service_duration CHECK (default_duration_min > 0)`；`CONSTRAINT ck_m1_service_hourly_rate CHECK (hourly_rate >= 0)`；`CONSTRAINT ck_m1_service_active CHECK (is_active IN (TRUE, FALSE))`

**附表B-5 `m1_worker_skill` 字段定义（共 2 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `worker_id` | `VARCHAR(32)` | NOT NULL | PK | 劳务人员用户编号 |
| 2 | `service_id` | `VARCHAR(32)` | NOT NULL | PK | 服务项目唯一编号 |

表级约束：`CONSTRAINT pk_m1_worker_skill PRIMARY KEY (worker_id, service_id)`；`CONSTRAINT fk_m1_skill_worker FOREIGN KEY (worker_id) REFERENCES m1_worker_profile (user_id)`；`CONSTRAINT fk_m1_skill_service FOREIGN KEY (service_id) REFERENCES m1_service_item (service_id)`

**附表B-6 `sys_user_credential` 字段定义（共 3 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `user_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m1_user(user_id) | 用户唯一业务编号 |
| 2 | `password_hash` | `VARCHAR(100)` | NOT NULL | — | BCrypt 加盐密码哈希 |
| 3 | `updated_at` | `TIMESTAMPTZ` | NOT NULL | 默认 CURRENT_TIMESTAMP | 最近更新时间戳 |

### M2 派单、排程与时间资源域（dispatch）

**附表B-7 `m2_availability` 字段定义（共 5 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `availability_id` | `VARCHAR(32)` | NOT NULL | PK | 单日可接单空档编号 |
| 2 | `worker_id` | `VARCHAR(32)` | NOT NULL | — | 劳务人员用户编号 |
| 3 | `service_date` | `DATE` | NOT NULL | — | 约定服务日期 |
| 4 | `start_time` | `TIME` | NOT NULL | — | 开始时刻（整分钟） |
| 5 | `end_time` | `TIME` | NOT NULL | — | 结束时刻（整分钟，早于24:00） |

表级约束：`CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)`；`EXCLUDE USING gist (worker_id WITH =, tsrange(service_date+start_time, service_date+end_time,'[)') WITH &&)`

**附表B-8 `m2_reservation` 字段定义（共 9 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `reservation_id` | `VARCHAR(32)` | NOT NULL | PK | 临时预约主单编号 |
| 2 | `elder_id` | `VARCHAR(32)` | NOT NULL | — | 老人用户编号 |
| 3 | `request_id` | `VARCHAR(32)` | NOT NULL | — | 客户端幂等请求号 |
| 4 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PENDING_MATCH', 'MATCHED', 'NO_CANDIDATE', 'CANCELLED', 'FINISHED') | 业务状态枚举 |
| 5 | `note` | `TEXT` | 可空 | — | 预约备注说明 |
| 6 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 7 | `service_date` | `DATE` | NOT NULL | — | 约定服务日期 |
| 8 | `start_time` | `TIME` | NOT NULL | — | 开始时刻（整分钟） |
| 9 | `end_time` | `TIME` | NOT NULL | — | 结束时刻（整分钟，早于24:00） |

表级约束：`UNIQUE(elder_id,request_id)`；`CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)`

**附表B-9 `m2_reservation_service` 字段定义（共 4 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `reservation_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m2_reservation | 临时预约主单编号 |
| 2 | `service_id` | `VARCHAR(32)` | NOT NULL | PK | 服务项目唯一编号 |
| 3 | `minutes` | `INT` | NOT NULL | CHECK (minutes BETWEEN 1 AND 1439) | 单项服务计划分钟数 |
| 4 | `hourly_rate` | `NUMERIC(10,2)` | NOT NULL | CHECK (hourly_rate>=0) | 服务时薪（元/小时，定点小数） |

表级约束：`PRIMARY KEY(reservation_id,service_id)`

**附表B-10 `m2_assignment` 字段定义（共 10 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `assignment_id` | `VARCHAR(32)` | NOT NULL | PK | 派单指派记录编号 |
| 2 | `reservation_id` | `VARCHAR(32)` | NOT NULL | FK->m2_reservation | 临时预约主单编号 |
| 3 | `worker_id` | `VARCHAR(32)` | NOT NULL | — | 劳务人员用户编号 |
| 4 | `score` | `NUMERIC(6,3)` | NOT NULL | CHECK (score BETWEEN 0 AND 100) | 自动派单加权综合得分（0–100） |
| 5 | `reason` | `TEXT` | NOT NULL | — | 业务操作/派单/变更/异常说明 |
| 6 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('ACTIVE', 'RETURNED', 'CANCELLED', 'FINISHED') | 业务状态枚举 |
| 7 | `order_id` | `VARCHAR(32)` | 可空 | UK | 关联统一上门工单编号 |
| 8 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 9 | `ended_at` | `TIMESTAMPTZ` | 可空 | — | 指派结束时刻 |
| 10 | `end_reason` | `TEXT` | 可空 | — | 指派结束/退单/取消原因 |

表级约束：`UNIQUE(reservation_id,worker_id)`

**附表B-11 `m2_time_window_slot` 字段定义（共 10 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `slot_id` | `VARCHAR(32)` | NOT NULL | PK | 时间窗口占用锁编号 |
| 2 | `owner_id` | `VARCHAR(32)` | NOT NULL | — | 被锁定人用户编号 |
| 3 | `owner_role` | `VARCHAR(32)` | NOT NULL | CHECK (owner_role IN ('ELDER', 'WORKER') | 被锁定人角色（ELDER/WORKER） |
| 4 | `source_type` | `VARCHAR(32)` | NOT NULL | CHECK (source_type IN ('RESERVATION', 'CONTRACT') | 上门来源类型（RESERVATION/CONTRACT） |
| 5 | `source_id` | `VARCHAR(32)` | NOT NULL | — | 来源主单号（预约号或合同号） |
| 6 | `visit_id` | `VARCHAR(32)` | NOT NULL | — | 单次上门标识（指派号或发生项号） |
| 7 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('LOCKED', 'RELEASED') | 业务状态枚举 |
| 8 | `service_date` | `DATE` | NOT NULL | — | 约定服务日期 |
| 9 | `start_time` | `TIME` | NOT NULL | — | 开始时刻（整分钟） |
| 10 | `end_time` | `TIME` | NOT NULL | — | 结束时刻（整分钟，早于24:00） |

表级约束：`CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)`；`UNIQUE(source_type,visit_id,owner_role)`；`EXCLUDE USING gist (owner_id WITH =, tsrange(service_date+start_time,service_date+end_time,'[)') WITH &&) WHERE (status='LOCKED')`

**附表B-12 `m2_once_settlement` 字段定义（共 13 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `order_id` | `VARCHAR(32)` | NOT NULL | UK | 关联统一上门工单编号 |
| 2 | `assignment_id` | `VARCHAR(32)` | NOT NULL | UK；FK->m2_assignment | 派单指派记录编号 |
| 3 | `elder_id` | `VARCHAR(32)` | NOT NULL | — | 老人用户编号 |
| 4 | `worker_id` | `VARCHAR(32)` | NOT NULL | — | 劳务人员用户编号 |
| 5 | `settlement_id` | `VARCHAR(32)` | NOT NULL | PK | 结算账单唯一编号 |
| 6 | `period_label` | `TEXT` | NOT NULL | — | 账期标签（YYYY-MM 或按次标签） |
| 7 | `amount` | `NUMERIC(10,2)` | NOT NULL | CHECK (amount>=0) | 最终实结金额（元） |
| 8 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PENDING', 'RECORDED', 'ADJUSTED') | 业务状态枚举 |
| 9 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 10 | `reviewer_id` | `VARCHAR(32)` | 可空 | — | 平台复核/裁决管理员编号 |
| 11 | `review_note` | `TEXT` | 可空 | — | 管理员复核或裁决理由 |
| 12 | `reviewed_at` | `TIMESTAMPTZ` | 可空 | — | 管理员复核或裁决时刻 |
| 13 | `quoted_amount` | `NUMERIC(10,2)` | NOT NULL | CHECK (quoted_amount>=0) | 下单时锁定的按次基准报价（元） |

表级约束：`CHECK (elder_id <> worker_id)`；`CHECK ((status='ADJUSTED' AND reviewer_id IS NOT NULL AND length(trim(coalesce(review_note,'')))>0 AND reviewed_at IS NOT NULL) OR (status<>'ADJUSTED' AND amount=quoted_amount))`

### M3 统一上门履约与异常域（fulfillment）

**附表B-13 `m3_work_order` 字段定义（共 17 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `order_id` | `VARCHAR(32)` | NOT NULL | PK | 关联统一上门工单编号 |
| 2 | `source_type` | `VARCHAR(32)` | NOT NULL | CHECK (source_type IN ('RESERVATION', 'CONTRACT') | 上门来源类型（RESERVATION/CONTRACT） |
| 3 | `source_id` | `VARCHAR(32)` | NOT NULL | — | 来源主单号（预约号或合同号） |
| 4 | `visit_id` | `VARCHAR(32)` | NOT NULL | — | 单次上门标识（指派号或发生项号） |
| 5 | `plan_id` | `VARCHAR(32)` | 可空 | — | 合同周期条款版本编号 |
| 6 | `idempotency_key` | `VARCHAR(80)` | NOT NULL | UK | 工单幂等防重键（source_type:visit_id） |
| 7 | `payload_hash` | `CHAR(64)` | NOT NULL | — | 建单载荷 SHA-256 摘要 |
| 8 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED') | 业务状态枚举 |
| 9 | `code_digest` | `TEXT` | 可空 | — | 6位现场服务码 HMAC-SHA256 摘要 |
| 10 | `code_expires_at` | `TIMESTAMPTZ` | 可空 | — | 服务码过期时刻 |
| 11 | `failed_attempts` | `INT` | NOT NULL | 默认 0；CHECK (failed_attempts>=0) | 服务码连续核验失败次数 |
| 12 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 13 | `elder_id` | `VARCHAR(32)` | NOT NULL | — | 老人用户编号 |
| 14 | `worker_id` | `VARCHAR(32)` | NOT NULL | — | 劳务人员用户编号 |
| 15 | `service_date` | `DATE` | NOT NULL | — | 约定服务日期 |
| 16 | `start_time` | `TIME` | NOT NULL | — | 开始时刻（整分钟） |
| 17 | `end_time` | `TIME` | NOT NULL | — | 结束时刻（整分钟，早于24:00） |

表级约束：`CHECK (elder_id <> worker_id)`；`CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)`；`CHECK ((source_type='CONTRACT')=(plan_id IS NOT NULL))`；`CHECK (idempotency_key=source_type||':'||visit_id)`；`UNIQUE(source_type,visit_id)`；`CHECK ((code_digest IS NULL)=(code_expires_at IS NULL) AND (status='PENDING_VISIT' OR code_digest IS NULL))`

**附表B-14 `m3_work_order_service` 字段定义（共 4 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `order_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m3_work_order | 关联统一上门工单编号 |
| 2 | `service_id` | `VARCHAR(32)` | NOT NULL | PK | 服务项目唯一编号 |
| 3 | `minutes` | `INT` | NOT NULL | CHECK (minutes BETWEEN 1 AND 1439) | 单项服务计划分钟数 |
| 4 | `service_name` | `TEXT` | NOT NULL | — | 建单时冻结的服务项目名称快照 |

表级约束：`PRIMARY KEY(order_id,service_id)`

**附表B-15 `m3_fulfillment_record` 字段定义（共 7 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `record_id` | `VARCHAR(32)` | NOT NULL | PK | 履约实绩凭证编号 |
| 2 | `order_id` | `VARCHAR(32)` | NOT NULL | UK；FK->m3_work_order | 关联统一上门工单编号 |
| 3 | `checkin_at` | `TIMESTAMPTZ` | 可空 | — | 核码签到实际时刻 |
| 4 | `checkout_at` | `TIMESTAMPTZ` | 可空 | — | 提交签退实际时刻 |
| 5 | `actual_minutes` | `INT` | 可空 | CHECK (actual_minutes>=0) | 实际履约整分钟数（向下取整） |
| 6 | `summary` | `TEXT` | 可空 | — | 劳务提交的实做服务说明 |
| 7 | `confirmed_at` | `TIMESTAMPTZ` | 可空 | — | 老人完工确认时刻 |

表级约束：`CHECK (checkout_at IS NULL OR (checkin_at IS NOT NULL AND checkout_at>=checkin_at AND length(trim(coalesce(summary,'')))>0))`；`CHECK ((checkout_at IS NULL)=(actual_minutes IS NULL))`；`CHECK (actual_minutes=floor(extract(epoch FROM checkout_at-checkin_at)/60))`；`CHECK (confirmed_at IS NULL OR (checkout_at IS NOT NULL AND confirmed_at>=checkout_at))`

**附表B-16 `m3_transition` 字段定义（共 7 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `event_id` | `VARCHAR(32)` | NOT NULL | PK | 状态迁移审计事件编号 |
| 2 | `order_id` | `VARCHAR(32)` | NOT NULL | FK->m3_work_order | 关联统一上门工单编号 |
| 3 | `from_status` | `VARCHAR(32)` | 可空 | CHECK (from_status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED') | 迁移前工单状态 |
| 4 | `to_status` | `VARCHAR(32)` | NOT NULL | CHECK (to_status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED') | 迁移后工单状态 |
| 5 | `actor_id` | `VARCHAR(32)` | NOT NULL | — | 操作发起人或确认人编号 |
| 6 | `reason` | `TEXT` | NOT NULL | — | 业务操作/派单/变更/异常说明 |
| 7 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |

**附表B-17 `m3_exception` 字段定义（共 10 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `case_id` | `VARCHAR(32)` | NOT NULL | PK | 履约异常案卷编号 |
| 2 | `order_id` | `VARCHAR(32)` | NOT NULL | FK->m3_work_order | 关联统一上门工单编号 |
| 3 | `kind` | `VARCHAR(32)` | NOT NULL | CHECK (kind IN ('LATE', 'ABSENT', 'MISSED', 'OVERTIME', 'INCOMPLETE', 'DISPUTE') | 异常或合同变更类型枚举 |
| 4 | `reported_by` | `VARCHAR(32)` | NOT NULL | — | 异常上报人或系统标识 |
| 5 | `reason` | `TEXT` | NOT NULL | — | 业务操作/派单/变更/异常说明 |
| 6 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 7 | `decision` | `VARCHAR(32)` | 可空 | CHECK (decision IN ('TO_CONFIRM', 'TERMINATE') | 管理员裁决结论（TO_CONFIRM/TERMINATE） |
| 8 | `reviewer_id` | `VARCHAR(32)` | 可空 | — | 平台复核/裁决管理员编号 |
| 9 | `review_note` | `TEXT` | 可空 | — | 管理员复核或裁决理由 |
| 10 | `reviewed_at` | `TIMESTAMPTZ` | 可空 | — | 管理员复核或裁决时刻 |

表级约束：`CHECK (num_nonnulls(decision,reviewer_id,review_note,reviewed_at) IN (0,4))`

**附表B-18 `m3_rating` 字段定义（共 4 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `order_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m3_work_order | 关联统一上门工单编号 |
| 2 | `rating` | `SMALLINT` | NOT NULL | CHECK (rating BETWEEN 1 AND 5) | 星级评分（1–5） |
| 3 | `comment` | `TEXT` | 可空 | — | 老人文字评语 |
| 4 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |

### M4 长期合同与周期薪资域（agreement）

**附表B-19 `m4_service_contract` 字段定义（共 10 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `contract_id` | `VARCHAR(32)` | NOT NULL | PK | 长期服务合同编号 |
| 2 | `elder_id` | `VARCHAR(32)` | NOT NULL | — | 老人用户编号 |
| 3 | `worker_id` | `VARCHAR(32)` | NOT NULL | — | 劳务人员用户编号 |
| 4 | `initiator_id` | `VARCHAR(32)` | NOT NULL | — | 合同发起方编号（老人或劳务） |
| 5 | `request_id` | `VARCHAR(32)` | NOT NULL | — | 客户端幂等请求号 |
| 6 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PENDING_CONFIRM', 'ACTIVE', 'PAUSED', 'TERMINATED', 'EXPIRED', 'REJECTED') | 业务状态枚举 |
| 7 | `start_date` | `DATE` | NOT NULL | — | 合同开始日期 |
| 8 | `end_date` | `DATE` | NOT NULL | — | 合同终止日期 |
| 9 | `renewed_from` | `VARCHAR(32)` | 可空 | FK->m4_service_contract | 续约前序合同编号（自引用外键） |
| 10 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |

表级约束：`CHECK (elder_id <> worker_id)`；`CHECK (initiator_id IN (elder_id,worker_id) AND end_date>=start_date)`；`UNIQUE(initiator_id,request_id)`

**附表B-20 `m4_recurring_plan` 字段定义（共 11 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `plan_id` | `VARCHAR(32)` | NOT NULL | PK | 合同周期条款版本编号 |
| 2 | `contract_id` | `VARCHAR(32)` | NOT NULL | FK->m4_service_contract | 长期服务合同编号 |
| 3 | `version_no` | `INT` | NOT NULL | CHECK (version_no>0) | 合同条款顺序版本号 |
| 4 | `frequency` | `VARCHAR(32)` | NOT NULL | CHECK (frequency IN ('WEEKLY', 'MONTHLY') | 周期频率（WEEKLY/MONTHLY） |
| 5 | `month_day` | `INT` | 可空 | CHECK (month_day BETWEEN 1 AND 31) | 月频固定上门日（1–31） |
| 6 | `start_time` | `TIME` | NOT NULL | — | 开始时刻（整分钟） |
| 7 | `end_time` | `TIME` | NOT NULL | — | 结束时刻（整分钟，早于24:00） |
| 8 | `effective_from` | `DATE` | NOT NULL | — | 条款版本生效起始日（含） |
| 9 | `effective_to` | `DATE` | NOT NULL | — | 条款版本失效截止日（不含） |
| 10 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PROPOSED', 'EFFECTIVE', 'SUPERSEDED', 'REJECTED') | 业务状态枚举 |
| 11 | `monthly_salary` | `NUMERIC(10,2)` | NOT NULL | CHECK (monthly_salary>=0) | 合同约定月固定薪资（元） |

表级约束：`UNIQUE(contract_id,version_no)`；`UNIQUE(contract_id,plan_id)`；`CHECK ((frequency='MONTHLY')=(month_day IS NOT NULL))`；`CHECK (effective_from < effective_to AND start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)`；`EXCLUDE USING gist (contract_id WITH =, daterange(effective_from,effective_to,'[)') WITH &&) WHERE (status='EFFECTIVE')`

**附表B-21 `m4_recurring_plan_weekday` 字段定义（共 2 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `plan_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m4_recurring_plan | 合同周期条款版本编号 |
| 2 | `weekday` | `INT` | NOT NULL | PK；CHECK (weekday BETWEEN 1 AND 7) | 周频上门星期（1–7） |

表级约束：`PRIMARY KEY(plan_id,weekday)`

**附表B-22 `m4_contract_service` 字段定义（共 3 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `plan_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m4_recurring_plan | 合同周期条款版本编号 |
| 2 | `service_id` | `VARCHAR(32)` | NOT NULL | PK | 服务项目唯一编号 |
| 3 | `minutes` | `INT` | NOT NULL | CHECK (minutes BETWEEN 1 AND 1439) | 单项服务计划分钟数 |

表级约束：`PRIMARY KEY(plan_id,service_id)`

**附表B-23 `m4_change` 字段定义（共 9 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `change_id` | `VARCHAR(32)` | NOT NULL | PK | 合同协商变更请求编号 |
| 2 | `contract_id` | `VARCHAR(32)` | NOT NULL | FK->m4_service_contract | 长期服务合同编号 |
| 3 | `plan_id` | `VARCHAR(32)` | NOT NULL | — | 合同周期条款版本编号 |
| 4 | `kind` | `VARCHAR(32)` | NOT NULL | CHECK (kind IN ('SIGN', 'AMEND', 'PAUSE', 'RESUME', 'LEAVE', 'TERMINATE') | 异常或合同变更类型枚举 |
| 5 | `effective_date` | `DATE` | NOT NULL | — | 变更生效日期或请假日期 |
| 6 | `proposer_id` | `VARCHAR(32)` | NOT NULL | — | 变更提议方用户编号 |
| 7 | `reason` | `TEXT` | NOT NULL | — | 业务操作/派单/变更/异常说明 |
| 8 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED') | 业务状态枚举 |
| 9 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |

表级约束：`FOREIGN KEY(contract_id,plan_id) REFERENCES m4_recurring_plan(contract_id,plan_id)`

**附表B-24 `m4_confirmation` 字段定义（共 4 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `change_id` | `VARCHAR(32)` | NOT NULL | PK；FK->m4_change | 合同协商变更请求编号 |
| 2 | `actor_id` | `VARCHAR(32)` | NOT NULL | PK | 操作发起人或确认人编号 |
| 3 | `approved` | `BOOLEAN` | NOT NULL | — | 确认意见（true 同意 / false 拒绝） |
| 4 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |

表级约束：`PRIMARY KEY(change_id,actor_id)`

**附表B-25 `m4_occurrence` 字段定义（共 6 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `visit_id` | `VARCHAR(32)` | NOT NULL | PK | 单次上门标识（指派号或发生项号） |
| 2 | `contract_id` | `VARCHAR(32)` | NOT NULL | FK->m4_service_contract | 长期服务合同编号 |
| 3 | `plan_id` | `VARCHAR(32)` | NOT NULL | — | 合同周期条款版本编号 |
| 4 | `service_date` | `DATE` | NOT NULL | — | 约定服务日期 |
| 5 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('SCHEDULED', 'CANCELLED', 'FINISHED') | 业务状态枚举 |
| 6 | `order_id` | `VARCHAR(32)` | 可空 | UK | 关联统一上门工单编号 |

表级约束：`FOREIGN KEY(contract_id,plan_id) REFERENCES m4_recurring_plan(contract_id,plan_id)`；`UNIQUE(plan_id,service_date)`

**附表B-26 `m4_period_settlement` 字段定义（共 12 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `contract_id` | `VARCHAR(32)` | NOT NULL | FK->m4_service_contract | 长期服务合同编号 |
| 2 | `elder_id` | `VARCHAR(32)` | NOT NULL | — | 老人用户编号 |
| 3 | `worker_id` | `VARCHAR(32)` | NOT NULL | — | 劳务人员用户编号 |
| 4 | `settlement_id` | `VARCHAR(32)` | NOT NULL | PK | 结算账单唯一编号 |
| 5 | `period_label` | `TEXT` | NOT NULL | — | 账期标签（YYYY-MM 或按次标签） |
| 6 | `amount` | `NUMERIC(10,2)` | NOT NULL | CHECK (amount>=0) | 最终实结金额（元） |
| 7 | `status` | `VARCHAR(32)` | NOT NULL | CHECK (status IN ('PENDING', 'RECORDED', 'ADJUSTED') | 业务状态枚举 |
| 8 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 9 | `base_amount` | `NUMERIC(10,2)` | NOT NULL | CHECK (base_amount>=0) | 合同约定基准月薪原额（元） |
| 10 | `period_start` | `DATE` | NOT NULL | — | 自然月账期起始日（月初1日） |
| 11 | `period_end` | `DATE` | NOT NULL | — | 自然月账期截止日（次月1日） |
| 12 | `differences` | `JSONB` | NOT NULL | — | 全月履约异常/请假/缺勤差异 JSON 数组 |

表级约束：`CHECK (elder_id <> worker_id)`；`UNIQUE(contract_id,period_start,period_end)`；`CHECK (extract(day FROM period_start)=1 AND period_end=(period_start+interval '1 month')::date)`；`CHECK (jsonb_typeof(differences)='array')`；`CHECK (status='ADJUSTED' OR amount=base_amount)`

**附表B-27 `m4_adjustment` 字段定义（共 7 个字段）**

| 序号 | 字段名 | SQL 类型 | 空值 | 键与列级约束 | 业务含义说明 |
| --- | --- | --- | --- | --- | --- |
| 1 | `adjustment_id` | `VARCHAR(32)` | NOT NULL | PK | 异常月薪人工复核台账编号 |
| 2 | `settlement_id` | `VARCHAR(32)` | NOT NULL | FK->m4_period_settlement | 结算账单唯一编号 |
| 3 | `reviewer_id` | `VARCHAR(32)` | NOT NULL | — | 平台复核/裁决管理员编号 |
| 4 | `reason` | `TEXT` | NOT NULL | CHECK (length(trim(reason) | 业务操作/派单/变更/异常说明 |
| 5 | `created_at` | `TIMESTAMPTZ` | NOT NULL | 默认 now() | 记录创建时间戳 |
| 6 | `old_amount` | `NUMERIC(10,2)` | NOT NULL | CHECK (old_amount>=0) | 复核前基准或原金额（元） |
| 7 | `new_amount` | `NUMERIC(10,2)` | NOT NULL | CHECK (new_amount>=0) | 复核后确认实结金额（元） |

## 附录 C：25 项基本事件处理完整存储读写对账表

本表逐项展开第六章 6 组子系统下的全部 25 项基本事件处理（含校准补齐的 `3.5` 与 `5.4`），核对每一处理的触发类型、输入、读取存储、写入存储与输出，直接服务于数据流图多层平衡性与代码一致性审计。

**附表C-1 全系统 25 项基本事件处理逐项输入、输出与存储读写明细**

| 编号 | 事件处理名称 | 触发类型 | 输入数据流 | 读取存储（R） | 写入存储（W） | 输出数据流 |
| --- | --- | --- | --- | --- | --- | --- |
| `1.1` | 用户登录与档案维护 | 外部业务 | 凭据或个人档案更新 | `D1` | `D1`（仅改档） | 令牌或档案回执 → 三端 |
| `1.2` | 劳务技能申报 | 外部业务 | 劳务技能项目清单 | `D1` | `D1` | 技能更新结果 → 劳务 |
| `1.3` | 目录、账号与运营管理 | 外部业务 | 目录/账号指令或统计查询 | `D1`（概览另只读 `D2–D5`） | `D1`（维护时） | 维护或运营统计结果 → 管理员 |
| `2.1` | 发布单日可接单空档 | 外部业务 | 日期与起止时间段 | `D1`、`D2` | `D2` | 空档发布结果 → 劳务 |
| `2.2` | 目录浏览与报价试算 | 外部业务 | 目录查询或项目组合与时段 | `D1`、`D2`、`D4` | 无（严格只读） | 目录清单或费用预览 → 老人 |
| `2.3` | 确认下单/重试与自动派单 | 外部业务 | 预约确认或无候选重试请求 | `D1`、`D2`、`D4` | `D2`、`D4` | 预约状态与派单回执 → 老人 |
| `2.4` | 劳务开工前退单与重派 | 外部业务 | 指派号与退单原因 | `D1`、`D2`、`D4` | `D2`、`D4` | 退单与重派结果 → 劳务 |
| `2.5` | 老人撤销未开工预约 | 外部业务 | 预约撤销申请 | `D2`、`D4` | `D2`、`D4` | 撤销生效结果 → 老人 |
| `3.1` | 合同起草与日程查询 | 外部业务 | 合同条款草案或日程查询 | `D1`、`D3`、`D4` | `D3`（起草时） | 草案回执或合同日程 → 双方 |
| `3.2` | 另一方确认签约与全期排程 | 外部业务 | 签约同意/拒绝意见 | `D1`、`D2`、`D3` | `D2`、`D3`、`D4` | 全期日程与生效回执 → 双方 |
| `3.3` | 合同请假、改约、暂停、恢复与解约 | 外部业务 | 变更请求与对方确认意见 | `D1`、`D2`、`D3`、`D4`、`D5` | `D2`、`D3`、`D4` | 变更生效结果 → 双方 |
| `3.4` | 到期合同自动终止归档 | 内部时间 | 业务日期越过合同 `end_date` | `D3` | `D3` | 合同 `EXPIRED` 状态 → `D3` |
| `3.5` | 落地到期周期变动与回填发生项 `[校准]` | 内部时间 | 到达变更生效日或滚动维护窗口 | `D1`、`D2`、`D3`、`D4` | `D2`、`D3`、`D4` | 生效条款/发生项/双锁/工单 |
| `4.1` | 查看本人任务与受限资料 | 外部业务 | 任务详情查询请求 | `D1`、`D4` | 无（严格只读） | 受限裁剪任务详情 → 双方 |
| `4.2` | 服务码申领与现场核验签到 | 外部业务 | 出码申请或 6 位服务码核验 | `D4` | `D4` | 限时服务码或签到回执 → 双方 |
| `4.3` | 劳务提交签退与实做说明 | 外部业务 | 实做说明与签退请求 | `D4` | `D4`、条件写 `D5` | 签退回执 → 劳务（超时写异常） |
| `4.4` | 老人完工确认与提交评价 | 外部业务 | 确认指令或 1–5 星评语 | `D4` | `D4` | 确认/评价结果 → 老人（触发 `6.1`） |
| `5.1` | 双方发起履约异议登记 | 外部业务 | 异常类型与事实陈述 | `D4`、`D5` | `D4`、`D5` | 异常受理回执 → 双方；待办 → 管理员 |
| `5.2` | 超越宽限超时异常登记 | 内部状态 | 签退超 15 分钟宽限事实 | `D4` | `D4`、`D5` | 超时异常待办 → 管理员 |
| `5.3` | 管理员异常核查与裁决 | 外部业务 | 裁决结论（退回/终止）与理由 | `D2`、`D4`、`D5` | `D4`、`D5`、条件写 `D2` | 裁决回执 → 双方/管理员（终止释双锁） |
| `5.4` | 扫描未签到缺勤工单 `[校准]` | 内部时间 | 业务时间越过窗尾仍 `PENDING_VISIT` | `D4` | `D4`、`D5` | 缺勤案卷与异常待办 → 管理员 |
| `6.1` | 按次工单完结/终止入账 | 内部状态 | 临时工单终态凭证 | `D2`、`D4`、`D5`、`D6` | `D2`（回写 `FINISHED`）、`D6` | 唯一按次结算账单 → `D6` |
| `6.2` | 自然月周期薪资月结归集 | 内部时间 | 进入次月月结日与上月差异 | `D3`、`D4`、`D5`、`D6` | `D6` | 自然月周期薪资账单 → `D6` |
| `6.3` | 管理员人工复核异常账单 | 外部业务 | 复核实结金额与调整理由 | `D5`、`D6` | `D6` | 复核生效回执 → 管理员；调整台账 → `D6` |
| `6.4` | 双方查询双轨费用/收入明细 | 外部业务 | 账单查询条件 | `D1`、`D6` | 无（严格只读） | 按次与合同双轨明细 → 双方 |

