# M3 统一工单与双方履约 · 数据模型

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [后端与接口](04-backend-design.md)

[完整 DDL](../../../../contracts/shared/development-kit/database/m3_fulfillment/01_schema.sql) · [种子](../../../../contracts/shared/development-kit/database/m3_fulfillment/02_seed.sql)

O1 连接 R1/A1，O2 连接 C1/P1/V1。预约历史允许多次指派，工单仅一张未取消。合同以发生项去重，订单包含服务名称和分钟快照，评级从已完成工单的独立记录聚合。

```mermaid
erDiagram
 m2_assignment |o..o| m3_work_order : temporary
 m4_occurrence |o..o| m3_work_order : recurring
 m3_work_order ||--|{ m3_work_order_service : contains
 m3_work_order ||--|| m3_fulfillment_record : evidence
 m3_work_order ||--|{ m3_transition : logs
 m3_work_order ||--o{ m3_exception : cases
 m3_work_order ||--o| m3_rating : review
```

两条虚线是互斥来源。校验 sourceType 和 planId 后再按对应来源查验，服务端拒绝跨来源拼接。

## 字段字典

同模块 REFERENCES 为物理外键，跨模块仅保存稳定标识，通过提供方核验。未出现 NOT NULL 且不属于主键的列可空。所有时间按上海业务日解释。表内列出列级声明，表后给出组合约束和索引。

### m3_work_order

统一工单及来源快照

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `order_id` | M3 工单 | `varchar(32) PRIMARY KEY` |
| `source_type` | 预约或合同 | `varchar(32) CHECK (source_type IN ('RESERVATION', 'CONTRACT')) NOT NULL` |
| `source_id` | 预约号或合同号 | `varchar(32) NOT NULL` |
| `visit_id` | 指派号或合同发生项号 | `varchar(32) NOT NULL` |
| `plan_id` | M4 条款版本标识 | `varchar(32)` |
| `idempotency_key` | 来源类型加冒号加发生标识 | `varchar(80) UNIQUE NOT NULL` |
| `payload_hash` | 规范载荷 SHA-256 十六进制 | `char(64) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED')) NOT NULL` |
| `code_digest` | 短期服务码的带密钥摘要 | `text` |
| `code_expires_at` | 失效时刻 | `timestamptz` |
| `failed_attempts` | 本次发码连续错误次数 | `int DEFAULT 0 CHECK(failed_attempts>=0) NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `elder_id` | M1 老人账号 | `varchar(32) NOT NULL` |
| `worker_id` | M1 劳务账号 | `varchar(32) NOT NULL` |
| `service_date` | 上海日历日期 | `date NOT NULL` |
| `start_time` | 含起点 | `time NOT NULL` |
| `end_time` | 不含终点 | `time NOT NULL` |

```sql
CHECK (elder_id <> worker_id)
CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)
CHECK ((source_type='CONTRACT')=(plan_id IS NOT NULL))
CHECK (idempotency_key=source_type||':'||visit_id)
UNIQUE(source_type,visit_id)
CHECK ((code_digest IS NULL)=(code_expires_at IS NULL) AND (status='PENDING_VISIT' OR code_digest IS NULL))
CREATE UNIQUE INDEX uk_m3_reservation_live ON m3_work_order(source_id) WHERE source_type='RESERVATION' AND status<>'CANCELLED';
CREATE INDEX ix_m3_worker_day ON m3_work_order(worker_id,service_date);
CREATE INDEX ix_m3_elder_day ON m3_work_order(elder_id,service_date);
CREATE INDEX ix_m3_source ON m3_work_order(source_type,source_id);
```

### m3_work_order_service

上门内容快照

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `order_id` | M3 工单 | `varchar(32) REFERENCES m3_work_order NOT NULL` |
| `service_id` | M1 服务项目 | `varchar(32) NOT NULL` |
| `minutes` | 该服务约定分钟 | `int CHECK (minutes BETWEEN 1 AND 1439) NOT NULL` |
| `service_name` | 建单时目录名称 | `text NOT NULL` |

```sql
PRIMARY KEY(order_id,service_id)
```

### m3_fulfillment_record

工单创建时同步初始化，按工单唯一

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `record_id` | 履约凭证 | `varchar(32) PRIMARY KEY` |
| `order_id` | M3 工单 | `varchar(32) UNIQUE REFERENCES m3_work_order NOT NULL` |
| `checkin_at` | 实际签到 | `timestamptz` |
| `checkout_at` | 实际签退 | `timestamptz` |
| `actual_minutes` | 实耗整分钟 | `int CHECK(actual_minutes>=0)` |
| `summary` | 服务完成说明 | `text` |
| `confirmed_at` | 老人确认完成时间 | `timestamptz` |

```sql
CHECK (checkout_at IS NULL OR (checkin_at IS NOT NULL AND checkout_at>=checkin_at AND length(trim(coalesce(summary,'')))>0))
CHECK ((checkout_at IS NULL)=(actual_minutes IS NULL))
CHECK (actual_minutes=floor(extract(epoch FROM checkout_at-checkin_at)/60))
CHECK (confirmed_at IS NULL OR (checkout_at IS NOT NULL AND confirmed_at>=checkout_at))
```

### m3_transition

工单状态审计，仅追加

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `event_id` | 流转事件 | `varchar(32) PRIMARY KEY` |
| `order_id` | M3 工单 | `varchar(32) REFERENCES m3_work_order NOT NULL` |
| `from_status` | 迁出状态，创建时为空 | `varchar(32) CHECK (from_status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED'))` |
| `to_status` | 迁入状态 | `varchar(32) CHECK (to_status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED')) NOT NULL` |
| `actor_id` | 操作者或 SYSTEM | `varchar(32) NOT NULL` |
| `reason` | 选择或处理依据 | `text NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |

```sql
CREATE INDEX ix_m3_events ON m3_transition(order_id,created_at);
```

### m3_exception

异常事实与审核轨迹

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `case_id` | 异常单 | `varchar(32) PRIMARY KEY` |
| `order_id` | M3 工单 | `varchar(32) REFERENCES m3_work_order NOT NULL` |
| `kind` | 事件类别 | `varchar(32) CHECK (kind IN ('LATE', 'ABSENT', 'MISSED', 'OVERTIME', 'INCOMPLETE', 'DISPUTE')) NOT NULL` |
| `reported_by` | 异常发起者 | `varchar(32) NOT NULL` |
| `reason` | 选择或处理依据 | `text NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `decision` | 处理决定 | `varchar(32) CHECK (decision IN ('TO_CONFIRM', 'TERMINATE'))` |
| `reviewer_id` | 平台复核人 | `varchar(32)` |
| `review_note` | 复核依据 | `text` |
| `reviewed_at` | 处理时刻 | `timestamptz` |

```sql
CHECK (num_nonnulls(decision,reviewer_id,review_note,reviewed_at) IN (0,4))
CREATE UNIQUE INDEX uk_m3_open_case ON m3_exception(order_id) WHERE decision IS NULL;
```

### m3_rating

完成后每单一次评价

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `order_id` | M3 工单 | `varchar(32) PRIMARY KEY REFERENCES m3_work_order` |
| `rating` | 一至五星 | `smallint CHECK(rating BETWEEN 1 AND 5) NOT NULL` |
| `comment` | 评价内容 | `text` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
