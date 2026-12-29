# 第 5 章 数据建模

系统以老人自主选择服务时间为前提，平台、老人、劳务人员三方围绕临时预约和长期合同协作。设计范围为上门生活协助与模拟结算记录。[总体架构](../../../design/baseline/overall-architecture.md) · [分支所有权矩阵](../../../../docs/git-branch-handbook.md) · [M1 平台契约](../../../../docs/contracts/platform/platform-contract.md)

M1 的五张表交付独立 SQL 草案。M2、M3、M4 的表名、字段和约束用于小组对齐，由各维护者在各自模块落地。数据库引擎、结算归属、窗口精确语义和打卡核验分别由 ADR-001 至 ADR-004 确认。

## 5.1 上下文数据模型

```mermaid
erDiagram
    USER ||--o| ELDER_PROFILE : "登记上门资料"
    USER ||--o| WORKER_PROFILE : "登记劳务档案"
    WORKER_PROFILE }o..o{ SERVICE_ITEM : "具备服务技能"
    USER ||..o{ TIME_WINDOW : "持有窗口占用"
    ELDER_PROFILE ||..o{ RESERVATION : "提出临时需求"
    WORKER_PROFILE |o..o{ RESERVATION : "获得指派"
    SERVICE_ITEM ||..o{ RESERVATION : "指定服务"
    ELDER_PROFILE ||..o{ SERVICE_CONTRACT : "订立合同"
    WORKER_PROFILE ||..o{ SERVICE_CONTRACT : "承接合同"
    SERVICE_CONTRACT }o..|{ SERVICE_ITEM : "约定服务"
    SERVICE_CONTRACT ||..|{ RECURRING_PLAN : "保留排期版本"
    RESERVATION |o..o{ TIME_WINDOW : "占用临时时段"
    SERVICE_CONTRACT |o..o{ TIME_WINDOW : "占用周期时段"
    RESERVATION |o..o| WORK_ORDER : "生成临时工单"
    RECURRING_PLAN |o..o{ WORK_ORDER : "生成周期工单"
    TIME_WINDOW }o..o{ WORK_ORDER : "约束双方服务时间"
    WORK_ORDER ||..|| FULFILLMENT_RECORD : "记录履约与评价"
    WORK_ORDER |o..o| SETTLEMENT_RECORD : "归集按次报酬"
    SERVICE_CONTRACT |o..o{ SETTLEMENT_RECORD : "归集周期薪资"
```

**图 5-1　居家养老服务上下文数据模型**

时间窗口是约束中心。临时预约和合同排期共用 M2 的占用机制，按老人和劳务人员各自的资源校验冲突。工单是执行中心。两种来源共用签到、签退、阶段确认、评价与异常处理，并向结算提供履约凭证。合同是长期关系中心。合同保存服务双方与条款，计划版本把重复规则展开为可执行日期，支持暂停与排期变更。结算记录的按次和周期归属互斥。

## 5.2 基于键的数据模型

```mermaid
erDiagram
    m1_user ||--o| m1_elder_profile : "扩展老人档案"
    m1_user ||--o| m1_worker_profile : "扩展劳务档案"
    m1_worker_profile ||--o{ m1_worker_skill : "登记技能"
    m1_service_item ||--o{ m1_worker_skill : "定义技能项目"
    m1_user ||..o{ m2_time_window_slot : "拥有占用"
    m1_user ||..o{ m2_reservation : "老人提出"
    m1_user |o..o{ m2_reservation : "劳务人员获指派"
    m1_service_item ||..o{ m2_reservation : "选定服务"
    m2_reservation |o..o{ m2_time_window_slot : "提供临时来源"
    m4_service_contract |o..o{ m2_time_window_slot : "提供合同来源"
    m1_user ||..o{ m3_work_order : "老人接受服务"
    m1_user ||..o{ m3_work_order : "劳务人员执行"
    m2_reservation |o..o| m3_work_order : "生成预约工单"
    m4_service_contract |o..o{ m3_work_order : "提供合同来源"
    m4_recurring_plan |o..o{ m3_work_order : "提供规则版本"
    m3_work_order ||--|{ m3_work_order_service : "包含服务明细"
    m1_service_item ||--o{ m3_work_order_service : "目录引用"
    m3_work_order ||..|| m3_fulfillment_record : "初始化履约记录"
    m3_work_order ||..o| m2_once_settlement : "作为按次依据"
    m1_user ||..o{ m2_once_settlement : "老人参与按次结算"
    m1_user ||..o{ m2_once_settlement : "劳务人员获得按次报酬"
    m1_user ||..o{ m4_service_contract : "老人签订"
    m1_user ||..o{ m4_service_contract : "劳务人员承接"
    m4_service_contract ||--|{ m4_contract_service : "约定服务明细"
    m1_service_item ||--o{ m4_contract_service : "目录引用"
    m4_service_contract ||..|{ m4_recurring_plan : "保留排期版本"
    m4_recurring_plan ||--o{ m4_recurring_plan_weekday : "按周指定星期"
    m4_service_contract ||..o{ m4_period_settlement : "作为周期依据"
    m1_user ||..o{ m4_period_settlement : "老人参与周期结算"
    m1_user ||..o{ m4_period_settlement : "劳务人员获得周期薪资"
    m1_user {
        VARCHAR(32) user_id PK
        VARCHAR(32) phone UK
    }
    m1_elder_profile {
        VARCHAR(32) user_id PK, FK
        VARCHAR(8) user_role FK
    }
    m1_worker_profile {
        VARCHAR(32) user_id PK, FK
        VARCHAR(8) user_role FK
    }
    m1_service_item {
        VARCHAR(32) service_id PK
    }
    m1_worker_skill {
        VARCHAR(32) worker_id PK, FK
        VARCHAR(32) service_id PK, FK
    }
    m2_time_window_slot {
        VARCHAR(32) slot_id PK
        VARCHAR(32) owner_user_id FK
        VARCHAR(32) reservation_id FK
        VARCHAR(32) contract_id FK
    }
    m2_reservation {
        VARCHAR(32) reservation_id PK
        VARCHAR(32) elder_id FK
        VARCHAR(32) service_id FK
        VARCHAR(32) assigned_worker_id FK
    }
    m2_once_settlement {
        VARCHAR(32) settlement_id PK
        VARCHAR(32) order_id FK, UK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
    }
    m3_work_order {
        VARCHAR(32) order_id PK
        VARCHAR(32) reservation_id FK, UK
        VARCHAR(32) contract_id FK
        VARCHAR(32) plan_id FK
        VARCHAR(64) idempotency_key UK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
    }
    m3_work_order_service {
        VARCHAR(32) order_id PK, FK
        VARCHAR(32) service_id PK, FK
    }
    m3_fulfillment_record {
        VARCHAR(32) record_id PK
        VARCHAR(32) order_id FK, UK
    }
    m4_service_contract {
        VARCHAR(32) contract_id PK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
    }
    m4_contract_service {
        VARCHAR(32) contract_id PK, FK
        VARCHAR(32) service_id PK, FK
    }
    m4_recurring_plan {
        VARCHAR(32) plan_id PK
        VARCHAR(32) contract_id FK
    }
    m4_recurring_plan_weekday {
        VARCHAR(32) plan_id PK, FK
        SMALLINT weekday PK
    }
    m4_period_settlement {
        VARCHAR(32) settlement_id PK
        VARCHAR(32) contract_id FK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
    }
```

**图 5-2　基于键的实体关系图**

关系从父实体读向子实体。`||` 表示必有一条，`o|` 表示零或一条，`o{` 表示零到多条，`|{` 表示一到多条。档案共享用户主键，用户到各档案为 `1:0..1`，通过角色保证扩展互斥。匹配前预约可无指派人，预约到工单为 `1:0..1`。合同到计划版本、合同和工单到各自服务明细为 `1:N`，新建时由所属模块写齐。工单与履约为 `1:1`，由 M3 在建单事务中初始化履约行，履约唯一外键保证至多一行。按次工单到结算为 `1:0..1`，合同到周期结算为 `1:0..N`。图中实线表达主键依赖。跨模块 FK 为逻辑引用，同模块 FK 为物理约束。[Mermaid ER 图语法](https://mermaid.js.org/syntax/entityRelationshipDiagram.html)

- **多值属性**。技能、合同服务、工单服务分别落在 `m1_worker_skill`、`m4_contract_service`、`m3_work_order_service`。工单保存建单时选定的服务 ID 集合，合同修改服务范围后仍可回看历史工单。合同的 `weekdays` 由 `m4_recurring_plan_weekday` 保存为每版本多行，星期取 1（周一）到 7（周日）。
- **计划版本**。`m4_recurring_plan` 保存版本号、频率、窗口、适用日期及暂停状态。草案采用段首含、段尾不含的版本有效日期，`effective_to` 为空表示开放段。M4 校验同一合同的规则有效段不重叠，展开时核对合同已生效、计划未暂停且日期在合同期限内。变更时结束旧段并创建新版本，既有工单保留 `plan_id` 及已约定窗口。涉及改期时同步处理 M2 资源占用。`next_generate_date` 只是展开游标，创建工单前还须核对排期规则和占用。
- **来源互斥**。`m3_work_order.source_type` 必填。`RESERVATION` 要求 `reservation_id` 非空，同时 `contract_id`、`plan_id`、`occurrence_key` 为空。`CONTRACT` 要求相反。行级 CHECK 可表达两个穷尽分支。M3 通过上游契约核验计划归属合同、服务双方、服务集合、发生日期和时间资源。对外 `sourceId` 取互斥列之一。M2 窗口也按 `source_type` 约束两个来源列中恰好一个非空。同一来源可以有多条窗口记录。
- **幂等与并发**。工单 `uk_m3_order_idempotency` 唯一且键非空，草案同时用 `UNIQUE(reservation_id)` 限制每预约一单，以 `UNIQUE(contract_id, occurrence_key)` 限制每个稳定发生项一单。临时幂等键沿用预约 ID，样张的一日一单周期键沿用合同 ID 加服务日期。若允许同日多次上门，发生项需区分具体上门。计划修订或重试应保持同一发生项标识稳定。同键同载荷重试返回既有结果，同键载荷冲突时拒绝。M2 负责原子校验并占用双方时间。
- **双轨结算**。ADR-002 推荐 M2 单写 `m2_once_settlement`，M4 单写 `m4_period_settlement`，通过统一只读 DTO 汇总。存在 SQL 消费需求时可由统一维护方提供只读视图。`settlementType` 从表归属确定，`refId` 分别取工单或合同 ID。样张 ID 原样投影，汇总使用 `(settlementType, settlementId)` 鉴别。周期记录按合同与结算期去重，通过 M3 读取该期的履约凭证。

## 5.3 具备完整属性的数据模型

```mermaid
erDiagram
    m1_user ||--o| m1_elder_profile : "扩展老人档案"
    m1_user ||--o| m1_worker_profile : "扩展劳务档案"
    m1_worker_profile ||--o{ m1_worker_skill : "登记技能"
    m1_service_item ||--o{ m1_worker_skill : "定义技能项目"
    m1_user ||..o{ m2_time_window_slot : "拥有占用"
    m1_user ||..o{ m2_reservation : "老人提出"
    m1_user |o..o{ m2_reservation : "劳务人员获指派"
    m1_service_item ||..o{ m2_reservation : "选定服务"
    m2_reservation |o..o{ m2_time_window_slot : "提供临时来源"
    m4_service_contract |o..o{ m2_time_window_slot : "提供合同来源"
    m1_user ||..o{ m3_work_order : "老人接受服务"
    m1_user ||..o{ m3_work_order : "劳务人员执行"
    m2_reservation |o..o| m3_work_order : "生成预约工单"
    m4_service_contract |o..o{ m3_work_order : "提供合同来源"
    m4_recurring_plan |o..o{ m3_work_order : "提供规则版本"
    m3_work_order ||--|{ m3_work_order_service : "包含服务明细"
    m1_service_item ||--o{ m3_work_order_service : "目录引用"
    m3_work_order ||..|| m3_fulfillment_record : "初始化履约记录"
    m3_work_order ||..o| m2_once_settlement : "作为按次依据"
    m1_user ||..o{ m2_once_settlement : "老人参与按次结算"
    m1_user ||..o{ m2_once_settlement : "劳务人员获得按次报酬"
    m1_user ||..o{ m4_service_contract : "老人签订"
    m1_user ||..o{ m4_service_contract : "劳务人员承接"
    m4_service_contract ||--|{ m4_contract_service : "约定服务明细"
    m1_service_item ||--o{ m4_contract_service : "目录引用"
    m4_service_contract ||..|{ m4_recurring_plan : "保留排期版本"
    m4_recurring_plan ||--o{ m4_recurring_plan_weekday : "按周指定星期"
    m4_service_contract ||..o{ m4_period_settlement : "作为周期依据"
    m1_user ||..o{ m4_period_settlement : "老人参与周期结算"
    m1_user ||..o{ m4_period_settlement : "劳务人员获得周期薪资"
    m1_user {
        VARCHAR(32) user_id PK
        VARCHAR(8) role
        VARCHAR(64) name
        VARCHAR(32) phone UK
        VARCHAR(8) status
    }
    m1_elder_profile {
        VARCHAR(32) user_id PK, FK
        VARCHAR(8) user_role FK
        SMALLINT age
        VARCHAR(255) address
        TEXT emergency_note
    }
    m1_worker_profile {
        VARCHAR(32) user_id PK, FK
        VARCHAR(8) user_role FK
        DECIMAL rating "3,2"
        INTEGER completed_orders
        TEXT available_summary
    }
    m1_service_item {
        VARCHAR(32) service_id PK
        VARCHAR(32) category
        VARCHAR(64) name
        INTEGER default_duration_min
        DECIMAL hourly_rate "10,2"
        BOOLEAN is_active
        TEXT description
    }
    m1_worker_skill {
        VARCHAR(32) worker_id PK, FK
        VARCHAR(32) service_id PK, FK
    }
    m2_time_window_slot {
        VARCHAR(32) slot_id PK
        VARCHAR(32) owner_user_id FK
        DATE service_date
        TIME start_time
        TIME end_time
        VARCHAR(24) source_type
        VARCHAR(32) reservation_id FK
        VARCHAR(32) contract_id FK
        VARCHAR(160) title
        VARCHAR(8) status
    }
    m2_reservation {
        VARCHAR(32) reservation_id PK
        VARCHAR(32) elder_id FK
        VARCHAR(32) service_id FK
        DATE service_date
        TIME window_start
        TIME window_end
        INTEGER required_minutes
        VARCHAR(20) status
        VARCHAR(32) assigned_worker_id FK
        DECIMAL match_score "7,2"
        TEXT match_reason
        TEXT note
        TIMESTAMP created_at
    }
    m2_once_settlement {
        VARCHAR(32) settlement_id PK
        VARCHAR(32) order_id FK, UK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
        VARCHAR(160) period_label
        DECIMAL amount "10,2"
        VARCHAR(8) status
        TIMESTAMP created_at
    }
    m3_work_order {
        VARCHAR(32) order_id PK
        VARCHAR(16) source_type
        VARCHAR(32) reservation_id FK, UK
        VARCHAR(32) contract_id FK
        VARCHAR(32) plan_id FK
        VARCHAR(64) occurrence_key
        VARCHAR(64) idempotency_key UK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
        DATE service_date
        TIME window_start
        TIME window_end
        VARCHAR(20) status
        VARCHAR(8) checkin_code
        TIMESTAMP created_at
    }
    m3_work_order_service {
        VARCHAR(32) order_id PK, FK
        VARCHAR(32) service_id PK, FK
        SMALLINT display_order
    }
    m3_fulfillment_record {
        VARCHAR(32) record_id PK
        VARCHAR(32) order_id FK, UK
        TIMESTAMP checkin_at
        BOOLEAN elder_confirmed_arrival
        TIMESTAMP checkout_at
        INTEGER actual_minutes
        TEXT service_summary
        BOOLEAN elder_confirmed_done
        SMALLINT rating
        TEXT review_comment
        TEXT exception_reason
        TEXT resolution_note
    }
    m4_service_contract {
        VARCHAR(32) contract_id PK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
        DATE start_date
        DATE end_date
        DECIMAL monthly_salary "10,2"
        VARCHAR(16) status
        BOOLEAN elder_confirmed
        BOOLEAN worker_confirmed
    }
    m4_contract_service {
        VARCHAR(32) contract_id PK, FK
        VARCHAR(32) service_id PK, FK
        SMALLINT display_order
    }
    m4_recurring_plan {
        VARCHAR(32) plan_id PK
        VARCHAR(32) contract_id FK
        INTEGER version_no
        VARCHAR(8) frequency
        SMALLINT month_day
        TIME window_start
        TIME window_end
        DATE effective_from
        DATE effective_to
        VARCHAR(12) rule_status
        DATE next_generate_date
        TEXT change_reason
        TIMESTAMP created_at
    }
    m4_recurring_plan_weekday {
        VARCHAR(32) plan_id PK, FK
        SMALLINT weekday PK
    }
    m4_period_settlement {
        VARCHAR(32) settlement_id PK
        VARCHAR(32) contract_id FK
        VARCHAR(32) elder_id FK
        VARCHAR(32) worker_id FK
        DATE period_start
        DATE period_end
        VARCHAR(160) period_label
        DECIMAL amount "10,2"
        VARCHAR(8) status
        TIMESTAMP created_at
    }
```

**图 5-3　按模块标注的完整属性实体关系图**

表名前缀确定写入归属。图中 `PK`、`FK`、`UK` 表示主键、引用键和唯一键，包含逻辑引用。组合键按字段组理解，完整约束见 5.4。小数精度标在图中属性注释。日期、时刻和时间点分别用 `DATE`、`TIME`、`TIMESTAMP` 表达。窗口、预约请求和工单计划时刻分开留存。

## 5.4 实体定义

`—` 表示没有声明默认值或额外键约束。可空字段以空值表达暂未采集、尚未发生或该分支不适用。表 5-1 至表 5-5 与 M1 SQL 草案对应，其余为模块对齐设计。

**表 5-1　用户账号（`m1_user`）**

登记三类角色的统一身份和账号状态。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `user_id` | `VARCHAR(32)` | PK | 否 | — | 稳定用户标识 |
| `role` | `VARCHAR(8)` | CHECK；与 user_id 组成 UK | 否 | ELDER / WORKER / ADMIN | 账号所属角色 |
| `name` | `VARCHAR(64)` | — | 否 | — | 姓名 |
| `phone` | `VARCHAR(32)` | UK | 否 | — | 联系电话，保留显示格式 |
| `status` | `VARCHAR(8)` | CHECK | 否 | ACTIVE / PAUSED；默认 ACTIVE | 账号可用状态 |

**表 5-2　老人档案（`m1_elder_profile`）**

按用户主键登记老人上门资料。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `user_id` | `VARCHAR(32)` | PK；与 user_role 组成 FK → m1_user(user_id, role) | 否 | — | 老人账号 |
| `user_role` | `VARCHAR(8)` | CHECK；复合 FK 的角色列 | 否 | 固定且默认 ELDER | 保证档案所挂账号为老人 |
| `age` | `SMALLINT` | CHECK ≥ 0 | 是 | — | 样张年龄，以岁计 |
| `address` | `VARCHAR(255)` | — | 是 | — | 上门服务地址 |
| `emergency_note` | `TEXT` | — | 是 | — | 上门注意事项 |

**表 5-3　劳务人员档案（`m1_worker_profile`）**

提供技能关联的父记录及劳务展示摘要。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `user_id` | `VARCHAR(32)` | PK；与 user_role 组成 FK → m1_user(user_id, role) | 否 | — | 劳务人员账号 |
| `user_role` | `VARCHAR(8)` | CHECK；复合 FK 的角色列 | 否 | 固定且默认 WORKER | 保证档案所挂账号为劳务人员 |
| `rating` | `DECIMAL(3,2)` | CHECK 1–5 | 是 | — | 历史评分展示摘要 |
| `completed_orders` | `INTEGER` | CHECK ≥ 0 | 是 | — | 历史完单数展示摘要 |
| `available_summary` | `TEXT` | — | 是 | — | 可接单说明，供页面展示 |

**表 5-4　服务项目（`m1_service_item`）**

供服务大厅展示、预约选择和技能匹配。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `service_id` | `VARCHAR(32)` | PK | 否 | — | 稳定服务项目编码 |
| `category` | `VARCHAR(32)` | CHECK | 否 | 保洁整理 / 衣物洗护 / 居家做饭 / 日常协助 | 目录分类 |
| `name` | `VARCHAR(64)` | — | 否 | — | 服务名称 |
| `default_duration_min` | `INTEGER` | CHECK > 0 | 否 | — | 建议服务时长，单位为分钟 |
| `hourly_rate` | `DECIMAL(10,2)` | CHECK ≥ 0 | 否 | — | 模拟按次服务参考时薪，单位为元/小时 |
| `is_active` | `BOOLEAN` | CHECK | 否 | TRUE / FALSE；默认 TRUE | 是否上架可预约 |
| `description` | `TEXT` | — | 否 | — | 大厅项目详情 |

**表 5-5　劳务技能关联（`m1_worker_skill`）**

每行登记一项劳务人员具备的服务技能。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `worker_id` | `VARCHAR(32)` | 复合 PK；FK → m1_worker_profile.user_id | 否 | — | 具备技能的劳务人员 |
| `service_id` | `VARCHAR(32)` | 复合 PK；FK → m1_service_item.service_id | 否 | — | 具备能力的服务项目 |

**表 5-6　时间窗口占用（`m2_time_window_slot`）**

按人员与日期记录一次占用，来源归入预约或合同。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `slot_id` | `VARCHAR(32)` | PK | 否 | — | 占用记录标识 |
| `owner_user_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 老人或劳务人员；角色由用户读取 |
| `service_date` | `DATE` | 窗口查询索引 | 否 | — | 单日时间表示的业务日期 |
| `start_time` | `TIME` | 窗口查询索引 | 否 | — | 占用开始 |
| `end_time` | `TIME` | CHECK > start_time；窗口查询索引 | 否 | — | 占用结束 |
| `source_type` | `VARCHAR(24)` | CHECK；来源互斥 | 否 | TEMP_RESERVATION / LONG_CONTRACT | 占用来源分类 |
| `reservation_id` | `VARCHAR(32)` | FK → m2_reservation.reservation_id；来源互斥 | 是 | — | 临时占用的预约 |
| `contract_id` | `VARCHAR(32)` | 逻辑 FK → m4_service_contract.contract_id；来源互斥 | 是 | — | 长期占用的合同 |
| `title` | `VARCHAR(160)` | — | 否 | — | 界面占用摘要 |
| `status` | `VARCHAR(8)` | CHECK | 否 | LOCKED / RELEASED | 是否占用资源 |

**表 5-7　预约单（`m2_reservation`）**

记录单次服务请求及匹配结果。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `reservation_id` | `VARCHAR(32)` | PK | 否 | — | 预约编号 |
| `elder_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 发起预约的老人 |
| `service_id` | `VARCHAR(32)` | 逻辑 FK → m1_service_item.service_id | 否 | — | 单次服务项目 |
| `service_date` | `DATE` | — | 否 | — | 请求日期 |
| `window_start` | `TIME` | — | 否 | — | 老人允许开始的时刻 |
| `window_end` | `TIME` | CHECK > window_start | 否 | — | 老人允许结束的时刻 |
| `required_minutes` | `INTEGER` | CHECK > 0；须能放入申请窗口 | 否 | — | 所需服务分钟数 |
| `status` | `VARCHAR(20)` | CHECK | 否 | PENDING_MATCH / MATCHED / NO_CANDIDATE / CANCELLED | 预约生命周期 |
| `assigned_worker_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id；MATCHED 时必填 | 是 | — | 指派劳务人员 |
| `match_score` | `DECIMAL(7,2)` | — | 是 | — | 匹配评分，评分尺度由 M2 定义 |
| `match_reason` | `TEXT` | — | 是 | — | 匹配依据 |
| `note` | `TEXT` | — | 是 | — | 老人提交的服务备注 |
| `created_at` | `TIMESTAMP` | — | 否 | — | 预约创建时间 |

**表 5-8　按次结算记录（`m2_once_settlement`）**

由 M2 写入单个预约工单对应的模拟报酬记录。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `settlement_id` | `VARCHAR(32)` | PK | 否 | — | 按次结算标识 |
| `order_id` | `VARCHAR(32)` | 逻辑 FK → m3_work_order.order_id；UK | 否 | — | 来源为预约且已满足按次结算条件的工单 |
| `elder_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 老人 ID，与工单一致 |
| `worker_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 劳务人员 ID，与工单一致 |
| `period_label` | `VARCHAR(160)` | — | 否 | — | 按次结算显示标签 |
| `amount` | `DECIMAL(10,2)` | CHECK ≥ 0 | 否 | — | 记录金额，以元计 |
| `status` | `VARCHAR(8)` | CHECK | 否 | PENDING / RECORDED | 待结算或已记录 |
| `created_at` | `TIMESTAMP` | — | 否 | — | 结算记录创建时间 |

**表 5-9　统一服务工单（`m3_work_order`）**

存储一次上门服务的任务、来源和计划时间。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `order_id` | `VARCHAR(32)` | PK | 否 | — | 统一工单标识 |
| `source_type` | `VARCHAR(16)` | CHECK；来源互斥 | 否 | RESERVATION / CONTRACT | 工单来源类型 |
| `reservation_id` | `VARCHAR(32)` | 逻辑 FK → m2_reservation.reservation_id；UK；来源互斥 | 是 | — | 预约来源引用 |
| `contract_id` | `VARCHAR(32)` | 逻辑 FK → m4_service_contract.contract_id；与 occurrence_key 组成 UK；来源互斥 | 是 | — | 合同来源引用 |
| `plan_id` | `VARCHAR(32)` | 逻辑 FK → m4_recurring_plan.plan_id；来源互斥 | 是 | — | 生成该任务的计划版本，须属于同一合同 |
| `occurrence_key` | `VARCHAR(64)` | 复合 UK 的发生项列；来源互斥 | 是 | — | 合同内的稳定发生项标识 |
| `idempotency_key` | `VARCHAR(64)` | UK uk_m3_order_idempotency | 否 | — | 统一建单防重键 |
| `elder_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 被服务老人，与来源一致 |
| `worker_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 指派劳务人员，与来源一致 |
| `service_date` | `DATE` | — | 否 | — | 计划上门日期 |
| `window_start` | `TIME` | — | 否 | — | 计划上门窗口开始 |
| `window_end` | `TIME` | CHECK > window_start | 否 | — | 计划上门窗口结束 |
| `status` | `VARCHAR(20)` | CHECK | 否 | PENDING_VISIT / IN_SERVICE / PENDING_CONFIRM / COMPLETED / EXCEPTION / CANCELLED / TERMINATED | 统一工单状态 |
| `checkin_code` | `VARCHAR(8)` | — | 否 | — | 样张的签到服务码，具体核验方式待 ADR-004 |
| `created_at` | `TIMESTAMP` | — | 否 | — | 工单创建时间 |

**表 5-10　工单服务明细（`m3_work_order_service`）**

记录建单时约定的服务项目及显示顺序。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `order_id` | `VARCHAR(32)` | 复合 PK；FK → m3_work_order.order_id；参与顺序 UK | 否 | — | 统一工单 |
| `service_id` | `VARCHAR(32)` | 复合 PK；逻辑 FK → m1_service_item.service_id | 否 | — | 工单内的服务项目 |
| `display_order` | `SMALLINT` | CHECK > 0；与 order_id 组成 UK | 否 | — | 工单内项目显示顺序，从 1 开始 |

**表 5-11　履约记录及评价（`m3_fulfillment_record`）**

按工单保存打卡、双方阶段确认、评价与异常处理。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `record_id` | `VARCHAR(32)` | PK | 否 | — | 履约记录标识 |
| `order_id` | `VARCHAR(32)` | FK → m3_work_order.order_id；UK | 否 | — | 所属工单 |
| `checkin_at` | `TIMESTAMP` | — | 是 | — | 劳务人员实际签到时间 |
| `elder_confirmed_arrival` | `BOOLEAN` | CHECK | 否 | TRUE / FALSE；默认 FALSE | 老人是否确认到达 |
| `checkout_at` | `TIMESTAMP` | 签退时应有签到；签退不得早于签到 | 是 | — | 劳务人员实际签退时间 |
| `actual_minutes` | `INTEGER` | CHECK ≥ 0 | 是 | — | 签到与签退间的有效实际分钟数 |
| `service_summary` | `TEXT` | — | 是 | — | 劳务人员提交的实际服务说明 |
| `elder_confirmed_done` | `BOOLEAN` | CHECK | 否 | TRUE / FALSE；默认 FALSE | 老人是否确认完成 |
| `rating` | `SMALLINT` | CHECK 1–5 | 是 | — | 老人提交的评价星级 |
| `review_comment` | `TEXT` | — | 是 | — | 老人评价文字 |
| `exception_reason` | `TEXT` | — | 是 | — | 履约异议或异常原因 |
| `resolution_note` | `TEXT` | — | 是 | — | 平台异常处理说明 |

**表 5-12　长期服务合同（`m4_service_contract`）**

保存双方、有效期限、薪资和确认状态。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `contract_id` | `VARCHAR(32)` | PK | 否 | — | 长期服务合同编号 |
| `elder_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 合同的老人参与方 |
| `worker_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 合同的劳务参与方 |
| `start_date` | `DATE` | — | 否 | — | 合同服务起始日 |
| `end_date` | `DATE` | CHECK ≥ start_date | 否 | — | 合同最后适用日期 |
| `monthly_salary` | `DECIMAL(10,2)` | CHECK > 0 | 否 | — | 样张约定月薪，以元计 |
| `status` | `VARCHAR(16)` | CHECK；ACTIVE 须双方确认 | 否 | PENDING_CONFIRM / ACTIVE / PAUSED / TERMINATED / EXPIRED | 合同生命周期 |
| `elder_confirmed` | `BOOLEAN` | CHECK | 否 | TRUE / FALSE；默认 FALSE | 老人确认合同 |
| `worker_confirmed` | `BOOLEAN` | CHECK | 否 | TRUE / FALSE；默认 FALSE | 劳务人员确认合同 |

**表 5-13　合同服务关联（`m4_contract_service`）**

表示合同约定的多项服务及显示顺序。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `contract_id` | `VARCHAR(32)` | 复合 PK；FK → m4_service_contract.contract_id；参与顺序 UK | 否 | — | 长期服务合同 |
| `service_id` | `VARCHAR(32)` | 复合 PK；逻辑 FK → m1_service_item.service_id | 否 | — | 约定服务项目 |
| `display_order` | `SMALLINT` | CHECK > 0；与 contract_id 组成 UK | 否 | — | 合同内项目显示顺序，从 1 开始 |

**表 5-14　周期计划版本（`m4_recurring_plan`）**

按合同保留每版时间规则、适用日期与变更原因。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `plan_id` | `VARCHAR(32)` | PK | 否 | — | 计划版本标识 |
| `contract_id` | `VARCHAR(32)` | FK → m4_service_contract.contract_id；参与版本 UK | 否 | — | 所属合同 |
| `version_no` | `INTEGER` | CHECK > 0；与 contract_id 组成 UK | 否 | — | 合同内的规则版本号 |
| `frequency` | `VARCHAR(8)` | CHECK | 否 | WEEKLY / MONTHLY | 周期规则频率 |
| `month_day` | `SMALLINT` | CHECK 1–31；月规则必填，周规则为空 | 是 | — | 月计划的日期序号 |
| `window_start` | `TIME` | — | 否 | — | 固定窗口起始时刻 |
| `window_end` | `TIME` | CHECK > window_start | 否 | — | 固定窗口结束时刻 |
| `effective_from` | `DATE` | 版本查询索引 | 否 | — | 版本适用起始日期，包含当日 |
| `effective_to` | `DATE` | CHECK > effective_from | 是 | — | 下一个版本的适用起始日，排除当日；空表示开放段 |
| `rule_status` | `VARCHAR(12)` | CHECK | 否 | SCHEDULED / PAUSED | 该版本是否允许周期展开 |
| `next_generate_date` | `DATE` | — | 否 | — | 下一候选生成日期，须核对有效期与规则 |
| `change_reason` | `TEXT` | — | 是 | — | 暂停或修改排期的原因 |
| `created_at` | `TIMESTAMP` | — | 否 | — | 版本创建时间 |

**表 5-15　规则星期明细（`m4_recurring_plan_weekday`）**

将周计划的星期数组拆成逐日规则。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `plan_id` | `VARCHAR(32)` | 复合 PK；FK → m4_recurring_plan.plan_id | 否 | — | 计划版本 |
| `weekday` | `SMALLINT` | 复合 PK；CHECK 1–7 | 否 | — | 周一为 1，周日为 7 |

**表 5-16　周期结算记录（`m4_period_settlement`）**

由 M4 按合同结算期维护模拟固定薪资。

| 字段名 | 数据类型 | 键／约束 | 可空 | 默认／枚举值 | 业务说明 |
| --- | --- | --- | --- | --- | --- |
| `settlement_id` | `VARCHAR(32)` | PK | 否 | — | 周期结算标识 |
| `contract_id` | `VARCHAR(32)` | FK → m4_service_contract.contract_id；参与结算期 UK | 否 | — | 关联合同 |
| `elder_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 老人 ID，与合同一致 |
| `worker_id` | `VARCHAR(32)` | 逻辑 FK → m1_user.user_id | 否 | — | 劳务人员 ID，与合同一致 |
| `period_start` | `DATE` | 与 contract_id、period_end 组成 UK | 否 | — | 结算期起始，包含当日 |
| `period_end` | `DATE` | 参与结算期 UK；CHECK > period_start | 否 | — | 结算期截止，排除当日 |
| `period_label` | `VARCHAR(160)` | — | 否 | — | 周期显示标签 |
| `amount` | `DECIMAL(10,2)` | CHECK ≥ 0 | 否 | — | 记录金额，以元计 |
| `status` | `VARCHAR(8)` | CHECK | 否 | PENDING / RECORDED | 待结算或已记录 |
| `created_at` | `TIMESTAMP` | — | 否 | — | 结算记录创建时间 |

### 关键索引与完整性

- `m1_user` 的 `ix_m1_user_role_status(role, status)` 服务于分角色的可用账号查询，`m1_service_item` 的 `ix_m1_service_active_category(is_active, category)` 对应大厅按上架状态和分类筛选。技能主键支持按人员取技能，`ix_m1_skill_service_worker(service_id, worker_id)` 支持按服务倒查候选人。两个档案分别以固定角色与 `(user_id, role)` 外键确保角色匹配。
- M2 草案的 `ix_m2_window_owner_date_time(owner_user_id, service_date, start_time, end_time)` 先按人员和日期定位待查记录，再按时刻过滤有效占用。左闭右开候选判定为 `existing.start_time < requested.end_time AND requested.start_time < existing.end_time`，只比对 `LOCKED` 记录。该索引用于缩小查询范围。并发防重由 M2 在同一资源占用操作中校验和提交，双方任一冲突都不得留下半边占用。申请窗口至少容纳 `required_minutes`。实际占用整窗或窗内部分待 ADR-003 确认。
- M3 草案使用 `uk_m3_order_idempotency(idempotency_key)` 支撑重复请求查单，`UNIQUE(order_id)` 的履约约束支持按工单读凭证。工单至少有一条服务明细，预约来源恰有一条且与预约服务一致。工单启动前的占用通过 M2 核验双方、发生日期和来源。计划时段应位于获准时段。实际履约时刻可因迟到、超时等落在计划时段外，仍须保留事实和异常说明。
- M4 草案以 `(contract_id, version_no)` 唯一保留版本序列，以 `(contract_id, effective_from)` 索引选择指定日期的适用版本。周规则至少有一个星期子行，月规则用 `month_day` 且无需星期子行，短月如何处理由 M4 对齐。按次结算用 `UNIQUE(order_id)`，周期结算用 `UNIQUE(contract_id, period_start, period_end)`，使两条轨道可独立防止同一笔结算重复入账。

## 5.5 与前端 Mock 数据视图的双向一致性核对

字段以 `domain.ts` 的对象类型为基准，样张值以 `seedData.ts` 的 `INITIAL_MOCK_DB` 为基准。平台契约实体字典中的 `availableRules` 及 `serviceNames[]` 属于描述性示意。本轮实际类型字段是 `availableSummary` 与 `serviceIds[]`，服务名称按服务 ID 查询目录得到。[domain.ts](../../../../frontend/src/types/domain.ts) · [seedData.ts](../../../../frontend/src/mock/seedData.ts)

**表 5-17　八类 Mock 对象与规范化表双向映射**

Mock 转入模型时保留原标识和业务值。模型投影到界面时恢复现有的字段名、可选字段和数组。一般驼峰字段与同义蛇形列一对一对应，特殊转换见下表。

| Mock 对象与核对样张 | Mock → 表 | 表 → Mock |
| --- | --- | --- |
| `users`／`User`，6 条。角色为 2 位老人、3 位劳务人员、1 位管理员 | `userId, role, name, phone, status` 写 `m1_user`。`age, address, emergencyNote` 写 `m1_elder_profile`；`rating, completedOrders, availableSummary` 写 `m1_worker_profile`；每个 `skills[]` 元素写 `m1_worker_skill`。 | 按 `user_id` 连接相应角色档案，关联行按 `service_id` 聚合 `skills`。管理员只投影公共字段，空的可选档案字段省略。 |
| `serviceItems`／`ServiceItem`，`SVC-01` 至 `SVC-05` | `serviceId, category, name, defaultDurationMin, hourlyRate, isActive, description` 写 `m1_service_item` 同义列。 | 目录还原原七个字段，时长以分钟显示，参考单价以元/小时显示，`isActive` 为布尔值。 |
| `timeWindowSlots`／`TimeWindowSlot`，`SLOT-001` 至 `SLOT-006` | `slotId, ownerUserId, date, startTime, endTime, title, status` 写 M2 窗口行，`date` 写 `service_date`。`ownerRole` 与用户角色核对；`TEMP_ORDER` 映射 `TEMP_RESERVATION` 并写 `reservation_id`，`CONTRACT` 映射 `LONG_CONTRACT` 并写 `contract_id`。 | 从用户取 `ownerRole`，从来源分支恢复 `occupancyType` 和 `sourceId`。日期和起止时刻按原格式投影。 |
| `reservations`／`Reservation`，2 条 | `reservationId, elderId, serviceId, serviceDate, windowStart, windowEnd, requiredMinutes, status, assignedWorkerId, matchScore, matchReason, note, createdAt` 写 `m2_reservation`。 | 读取同义列，暂未匹配的可空字段省略，保留申请窗口和匹配解释。 |
| `serviceContracts`／`ServiceContract`，2 条 | `contractId, elderId, workerId, startDate, endDate, monthlySalary, status, elderConfirmed, workerConfirmed` 写 `m4_service_contract`。`serviceIds[]` 按现有顺序拆行写 `m4_contract_service`；`windowStart, windowEnd, nextGenerateDate` 写计划版本，`weekdays[]` 拆为星期子行。 | 按 `display_order` 合并服务 ID，取该视图选定的当前或候选计划版本，按星期值升序合并 `weekdays`。两个样张均为周计划；若发布月计划，需扩充 DTO 表达月规则。 |
| `workOrders`／`WorkOrder`，4 条 | `orderId, sourceType, idempotencyKey, elderId, workerId, serviceDate, windowStart, windowEnd, status, checkinCode, createdAt` 写 M3 工单行。`sourceId` 按类型写互斥的预约或合同列，合同来源另关联适用计划和发生项。`serviceIds[]` 写 `m3_work_order_service`。 | 按来源列恢复 `sourceId`，按 `display_order` 恢复 `serviceIds`。样张幂等键原样返回，计划关联与发生项标识由业务模块持有。 |
| `fulfillmentRecords`／`FulfillmentRecord`，4 条 | `recordId, orderId, checkinAt, elderConfirmedArrival, checkoutAt, actualMinutes, serviceSummary, elderConfirmedDone, rating, reviewComment, exceptionReason, resolutionNote` 写一张 M3 履约表。 | 按工单唯一外键读取，保留两个确认布尔值，空的可选时间、评语与异常字段省略。 |
| `settlementRecords`／`SettlementRecord`，2 条 | `settlementType` 选择 M2 按次或 M4 周期表，`refId` 分别写 `order_id` 或 `contract_id`；`settlementId, elderId, workerId, periodLabel, amount, status, createdAt` 写对应的通用字段。周期起止来自结构化结算期。 | 双表投影成统一 DTO，以表归属恢复类型，以相应引用列恢复 `refId`。沿用已保存的周期或按次展示文字。 |

日期和时刻投影为 `YYYY-MM-DD`、`HH:mm`。样张时间点保留 `YYYY-MM-DD HH:mm` 显示，由适配层解析。联调接口使用 ISO 8601 并统一业务时区。计划 ID、版本号、发生项标识和结构化结算期由所属模块提供。[跨模块契约](../../../../docs/contracts/README.md)

### 样张一致性边界

- `SET-2026-02.refId` 为 `WO-2026-098`，当前 `workOrders` 样张缺这张历史工单。映射保留原引用值。联调导入前由 M3/M2 补齐来源或共同更正样张。
- `WO-2026-101`、`WO-2026-104` 在占用快照中无同日、同来源的双方窗口。`SLOT-005`、`SLOT-006` 已有 12 月 14 日合同占用，对应工单尚未出现在快照。两个列表对历史与未来排期的覆盖范围不同，跨表导入时需由 M2/M3 对齐历史占用与未来预留策略。
- `CTR-2026-01` 的服务默认时长合计为 180 分钟，合同及工单样张窗口为 120 分钟。组合服务的约定时长、校验方式和是否拆分任务由 ADR-003 确认。
- Mock 周期生成演示使用同一日期键阻止重复建单。完整周期生成须从所选版本计算下个发生项，并先通过 M2 取得占用。[Mock 周期生成](../../../../frontend/src/mock/mockStore.tsx)

## 协作工程附录

M1 维护标识与只读字段契约、独立建表草案和五表样张种子。按脚本顺序导入空库后，M1 视图可还原 6 个用户、5 个服务项目与 9 条技能关系。其余对象由 M2 至 M4 按各自契约及所有权交付，跨模块引用校验、原子资源占用和结算归属在契约冻结及联调阶段验收。[对齐契约](../../../../docs/contracts/platform/data-model-alignment.md) · [建表草案](../../../../backend/src/main/resources/db/platform/01_schema.sql) · [样张种子](../../../../backend/src/main/resources/db/platform/02_seed.sql)
