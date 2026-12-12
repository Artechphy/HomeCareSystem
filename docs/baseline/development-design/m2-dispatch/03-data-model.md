# M2 预约派单与时间窗口 · 数据模型

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [后端与接口](04-backend-design.md)

[完整 DDL](../../../../contracts/shared/development-kit/database/m2_dispatch/01_schema.sql) · [种子](../../../../contracts/shared/development-kit/database/m2_dispatch/02_seed.sql)

R1 → A1 → O1，80 分钟保洁与 40 分钟洗护合计 120 分钟。R2 在 07:00 无可用人员。锁表按 owner_id 做范围排他，owner_role 区分同次上门双方。预约行不冗余保存当前劳务，查询有效指派。

```mermaid
erDiagram
 m1_user ||..o{ m2_availability : publishes
 m2_reservation ||--|{ m2_reservation_service : items
 m2_reservation ||--o{ m2_assignment : attempts
 m2_assignment ||..o{ m2_time_window_slot : occupies
 m4_occurrence ||..o{ m2_time_window_slot : occupies
 m2_assignment ||--o| m2_once_settlement : pays
 m3_work_order ||..o| m2_once_settlement : evidence
```

## 字段字典

同模块 REFERENCES 为物理外键，跨模块仅保存稳定标识，通过提供方核验。未出现 NOT NULL 且不属于主键的列可空。所有时间按上海业务日解释。表内列出列级声明，表后给出组合约束和索引。

### m2_availability

劳务发布的单日可接单时段

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `availability_id` | 发布时段 | `varchar(32) PRIMARY KEY` |
| `worker_id` | M1 劳务账号 | `varchar(32) NOT NULL` |
| `service_date` | 上海日历日期 | `date NOT NULL` |
| `start_time` | 含起点 | `time NOT NULL` |
| `end_time` | 不含终点 | `time NOT NULL` |

```sql
CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)
EXCLUDE USING gist (worker_id WITH =, tsrange(service_date+start_time, service_date+end_time,'[)') WITH &&)
```

### m2_reservation

临时预约及提交防重

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `reservation_id` | 预约标识 | `varchar(32) PRIMARY KEY` |
| `elder_id` | M1 老人账号 | `varchar(32) NOT NULL` |
| `request_id` | 调用方生成的本次提交键 | `varchar(32) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PENDING_MATCH', 'MATCHED', 'NO_CANDIDATE', 'CANCELLED', 'FINISHED')) NOT NULL` |
| `note` | 老人补充说明 | `text` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `service_date` | 上海日历日期 | `date NOT NULL` |
| `start_time` | 含起点 | `time NOT NULL` |
| `end_time` | 不含终点 | `time NOT NULL` |

```sql
UNIQUE(elder_id,request_id)
CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)
CREATE INDEX ix_m2_elder_day ON m2_reservation(elder_id,service_date);
```

### m2_reservation_service

每项服务的时长与锁定时薪

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `reservation_id` | 预约标识 | `varchar(32) REFERENCES m2_reservation NOT NULL` |
| `service_id` | M1 服务项目 | `varchar(32) NOT NULL` |
| `minutes` | 该服务约定分钟 | `int CHECK (minutes BETWEEN 1 AND 1439) NOT NULL` |
| `hourly_rate` | 元每小时，预约表存报价快照 | `numeric(10,2) CHECK (hourly_rate>=0) NOT NULL` |

```sql
PRIMARY KEY(reservation_id,service_id)
```

### m2_assignment

每次指派独立留痕，退单不覆盖

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `assignment_id` | 本次临时指派 | `varchar(32) PRIMARY KEY` |
| `reservation_id` | 预约标识 | `varchar(32) REFERENCES m2_reservation NOT NULL` |
| `worker_id` | M1 劳务账号 | `varchar(32) NOT NULL` |
| `score` | 百分制匹配分 | `numeric(6,3) CHECK (score BETWEEN 0 AND 100) NOT NULL` |
| `reason` | 选择或处理依据 | `text NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('ACTIVE', 'RETURNED', 'CANCELLED', 'FINISHED')) NOT NULL` |
| `order_id` | M3 工单 | `varchar(32) UNIQUE` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `ended_at` | 结束时刻 | `timestamptz` |
| `end_reason` | 结束原因 | `text` |

```sql
UNIQUE(reservation_id,worker_id)
CREATE UNIQUE INDEX uk_m2_current ON m2_assignment(reservation_id) WHERE status IN ('ACTIVE','FINISHED');
```

### m2_time_window_slot

每次访问为双方各锁一行，跨轨统一排他

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `slot_id` | 单方占用记录 | `varchar(32) PRIMARY KEY` |
| `owner_id` | 被占用账号 | `varchar(32) NOT NULL` |
| `owner_role` | 被占用身份 | `varchar(32) CHECK (owner_role IN ('ELDER', 'WORKER')) NOT NULL` |
| `source_type` | 预约或合同 | `varchar(32) CHECK (source_type IN ('RESERVATION', 'CONTRACT')) NOT NULL` |
| `source_id` | 预约号或合同号 | `varchar(32) NOT NULL` |
| `visit_id` | 指派号或合同发生项号 | `varchar(32) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('LOCKED', 'RELEASED')) NOT NULL` |
| `service_date` | 上海日历日期 | `date NOT NULL` |
| `start_time` | 含起点 | `time NOT NULL` |
| `end_time` | 不含终点 | `time NOT NULL` |

```sql
CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)
UNIQUE(source_type,visit_id,owner_role)
EXCLUDE USING gist (owner_id WITH =, tsrange(service_date+start_time,service_date+end_time,'[)') WITH &&) WHERE (status='LOCKED')
CREATE INDEX ix_m2_source ON m2_time_window_slot(source_type,source_id,service_date);
```

### m2_once_settlement

按次结算，仅临时履约

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `order_id` | M3 工单 | `varchar(32) UNIQUE NOT NULL` |
| `assignment_id` | 本次临时指派 | `varchar(32) UNIQUE REFERENCES m2_assignment NOT NULL` |
| `elder_id` | M1 老人账号 | `varchar(32) NOT NULL` |
| `worker_id` | M1 劳务账号 | `varchar(32) NOT NULL` |
| `settlement_id` | 本轨结算号 | `varchar(32) PRIMARY KEY` |
| `period_label` | 展示期间 | `text NOT NULL` |
| `amount` | 当前金额，元 | `numeric(10,2) CHECK (amount>=0) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PENDING', 'RECORDED', 'ADJUSTED')) NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `reviewer_id` | 平台复核人 | `varchar(32)` |
| `review_note` | 复核依据 | `text` |
| `reviewed_at` | 处理时刻 | `timestamptz` |
| `quoted_amount` | 原报价，元 | `numeric(10,2) CHECK (quoted_amount>=0) NOT NULL` |

```sql
CHECK (elder_id <> worker_id)
CHECK ((status='ADJUSTED' AND reviewer_id IS NOT NULL AND length(trim(coalesce(review_note,'')))>0 AND reviewed_at IS NOT NULL) OR (status<>'ADJUSTED' AND amount=quoted_amount))
```
