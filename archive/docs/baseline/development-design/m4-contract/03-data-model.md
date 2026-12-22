# M4 长期合同与周期薪资 · 数据模型

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [后端与接口](04-backend-design.md)

[完整 DDL](../../../../contracts/shared/development-kit/database/m4_contract/01_schema.sql) · [种子](../../../../contracts/shared/development-kit/database/m4_contract/02_seed.sql)

C1 合同期为 2027 年 1 月，P1 每周一 09:00–11:00，生成 V1–V4，对应 O2–O5。H1 记录双方签约决定。B2 为 2800 元待核计划，只有复核或月结后才计入已登记金额。

```mermaid
erDiagram
 m4_service_contract ||--|{ m4_recurring_plan : versions
 m4_recurring_plan ||--o{ m4_recurring_plan_weekday : weekly
 m4_recurring_plan ||--|{ m4_contract_service : details
 m4_recurring_plan ||--o{ m4_occurrence : expands
 m4_service_contract ||--|{ m4_change : requests
 m4_change ||--o{ m4_confirmation : votes
 m4_service_contract ||--o{ m4_period_settlement : periods
 m4_period_settlement ||--o{ m4_adjustment : audit
```

## 字段字典

同模块 REFERENCES 为物理外键，跨模块仅保存稳定标识，通过提供方核验。未出现 NOT NULL 且不属于主键的列可空。所有时间按上海业务日解释。表内列出列级声明，表后给出组合约束和索引。

### m4_service_contract

固定双方的有限期合同

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `contract_id` | 合同标识 | `varchar(32) PRIMARY KEY` |
| `elder_id` | M1 老人账号 | `varchar(32) NOT NULL` |
| `worker_id` | M1 劳务账号 | `varchar(32) NOT NULL` |
| `initiator_id` | 发起人 | `varchar(32) NOT NULL` |
| `request_id` | 调用方生成的本次提交键 | `varchar(32) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PENDING_CONFIRM', 'ACTIVE', 'PAUSED', 'TERMINATED', 'EXPIRED', 'REJECTED')) NOT NULL` |
| `start_date` | 合同起日，含 | `date NOT NULL` |
| `end_date` | 合同止日，含 | `date NOT NULL` |
| `renewed_from` | 续约前的合同 | `varchar(32) REFERENCES m4_service_contract` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |

```sql
CHECK (elder_id <> worker_id)
CHECK (initiator_id IN (elder_id,worker_id) AND end_date>=start_date)
UNIQUE(initiator_id,request_id)
CREATE INDEX ix_m4_parties ON m4_service_contract(worker_id,elder_id,status);
```

### m4_recurring_plan

不可变条款版本，生效区间左闭右开

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `plan_id` | M4 条款版本标识 | `varchar(32) PRIMARY KEY` |
| `contract_id` | 合同标识 | `varchar(32) REFERENCES m4_service_contract NOT NULL` |
| `version_no` | 合同内递增版本 | `int CHECK(version_no>0) NOT NULL` |
| `frequency` | 周期单位 | `varchar(32) CHECK (frequency IN ('WEEKLY', 'MONTHLY')) NOT NULL` |
| `month_day` | 每月日期 | `int CHECK(month_day BETWEEN 1 AND 31)` |
| `start_time` | 含起点 | `time NOT NULL` |
| `end_time` | 不含终点 | `time NOT NULL` |
| `effective_from` | 适用起日，含 | `date NOT NULL` |
| `effective_to` | 适用截止，不含 | `date NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PROPOSED', 'EFFECTIVE', 'SUPERSEDED', 'REJECTED')) NOT NULL` |
| `monthly_salary` | 约定月薪，元 | `numeric(10,2) CHECK (monthly_salary>=0) NOT NULL` |

```sql
UNIQUE(contract_id,version_no)
UNIQUE(contract_id,plan_id)
CHECK ((frequency='MONTHLY')=(month_day IS NOT NULL))
CHECK (effective_from < effective_to AND start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)
EXCLUDE USING gist (contract_id WITH =, daterange(effective_from,effective_to,'[)') WITH &&) WHERE (status='EFFECTIVE')
```

### m4_recurring_plan_weekday

周规则指定 ISO 星期

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `plan_id` | M4 条款版本标识 | `varchar(32) REFERENCES m4_recurring_plan NOT NULL` |
| `weekday` | 周一为 1 | `int CHECK(weekday BETWEEN 1 AND 7) NOT NULL` |

```sql
PRIMARY KEY(plan_id,weekday)
```

### m4_contract_service

按版本保存约定的服务分钟数

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `plan_id` | M4 条款版本标识 | `varchar(32) REFERENCES m4_recurring_plan NOT NULL` |
| `service_id` | M1 服务项目 | `varchar(32) NOT NULL` |
| `minutes` | 该服务约定分钟 | `int CHECK (minutes BETWEEN 1 AND 1439) NOT NULL` |

```sql
PRIMARY KEY(plan_id,service_id)
```

### m4_change

双方确认的签约、变更或暂停等请求

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `change_id` | 待确认请求 | `varchar(32) PRIMARY KEY` |
| `contract_id` | 合同标识 | `varchar(32) REFERENCES m4_service_contract NOT NULL` |
| `plan_id` | M4 条款版本标识 | `varchar(32) NOT NULL` |
| `kind` | 事件类别 | `varchar(32) CHECK (kind IN ('SIGN', 'AMEND', 'PAUSE', 'RESUME', 'LEAVE', 'TERMINATE')) NOT NULL` |
| `effective_date` | 操作影响的首日 | `date NOT NULL` |
| `proposer_id` | 提议人 | `varchar(32) NOT NULL` |
| `reason` | 选择或处理依据 | `text NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')) NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |

```sql
FOREIGN KEY(contract_id,plan_id) REFERENCES m4_recurring_plan(contract_id,plan_id)
CREATE UNIQUE INDEX uk_m4_pending ON m4_change(contract_id) WHERE status='PENDING';
```

### m4_confirmation

参与方对特定请求的不可覆盖决定

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `change_id` | 待确认请求 | `varchar(32) REFERENCES m4_change NOT NULL` |
| `actor_id` | 操作者或 SYSTEM | `varchar(32) NOT NULL` |
| `approved` | 同意标记 | `boolean NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |

```sql
PRIMARY KEY(change_id,actor_id)
```

### m4_occurrence

展开后每次上门的稳定标识

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `visit_id` | 指派号或合同发生项号 | `varchar(32) PRIMARY KEY` |
| `contract_id` | 合同标识 | `varchar(32) REFERENCES m4_service_contract NOT NULL` |
| `plan_id` | M4 条款版本标识 | `varchar(32) NOT NULL` |
| `service_date` | 上海日历日期 | `date NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('SCHEDULED', 'CANCELLED', 'FINISHED')) NOT NULL` |
| `order_id` | M3 工单 | `varchar(32) UNIQUE` |

```sql
FOREIGN KEY(contract_id,plan_id) REFERENCES m4_recurring_plan(contract_id,plan_id)
UNIQUE(plan_id,service_date)
CREATE UNIQUE INDEX uk_m4_live_day ON m4_occurrence(contract_id,service_date) WHERE status<>'CANCELLED';
```

### m4_period_settlement

按自然月记录固定薪资与履约差异

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `contract_id` | 合同标识 | `varchar(32) REFERENCES m4_service_contract NOT NULL` |
| `elder_id` | M1 老人账号 | `varchar(32) NOT NULL` |
| `worker_id` | M1 劳务账号 | `varchar(32) NOT NULL` |
| `settlement_id` | 本轨结算号 | `varchar(32) PRIMARY KEY` |
| `period_label` | 展示期间 | `text NOT NULL` |
| `amount` | 当前金额，元 | `numeric(10,2) CHECK (amount>=0) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `varchar(32) CHECK (status IN ('PENDING', 'RECORDED', 'ADJUSTED')) NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `base_amount` | 约定额，元 | `numeric(10,2) CHECK (base_amount>=0) NOT NULL` |
| `period_start` | 自然月首日 | `date NOT NULL` |
| `period_end` | 次月首日，不含 | `date NOT NULL` |
| `differences` | Delta 数组，记录计划与履约差异 | `jsonb NOT NULL` |

```sql
CHECK (elder_id <> worker_id)
UNIQUE(contract_id,period_start,period_end)
CHECK (extract(day FROM period_start)=1 AND period_end=(period_start+interval '1 month')::date)
CHECK (jsonb_typeof(differences)='array')
CHECK (status='ADJUSTED' OR amount=base_amount)
```

### m4_adjustment

薪资复核台账，确认原额也留痕

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `adjustment_id` | 调整流水 | `varchar(32) PRIMARY KEY` |
| `settlement_id` | 本轨结算号 | `varchar(32) REFERENCES m4_period_settlement NOT NULL` |
| `reviewer_id` | 平台复核人 | `varchar(32) NOT NULL` |
| `reason` | 选择或处理依据 | `text CHECK(length(trim(reason))>0) NOT NULL` |
| `created_at` | 写入时刻 | `timestamptz DEFAULT now() NOT NULL` |
| `old_amount` | 复核前金额 | `numeric(10,2) CHECK (old_amount>=0) NOT NULL` |
| `new_amount` | 复核后金额 | `numeric(10,2) CHECK (new_amount>=0) NOT NULL` |
