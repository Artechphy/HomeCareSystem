# M1 平台框架 · 数据模型

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [后端与接口](04-backend-design.md)

[完整 DDL](../../../../contracts/shared/development-kit/database/m1_platform/01_schema.sql) · [种子](../../../../contracts/shared/development-kit/database/m1_platform/02_seed.sql)

示例 U-WORKER-01 通过技能映射拥有 SVC-01、02、03。可用时间文字不作为排班证据。用户与角色组合唯一，档案固定角色常量，反向技能索引支持按服务找人。

```mermaid
erDiagram
  m1_user ||--o| m1_elder_profile : elderly
  m1_user ||--o| m1_worker_profile : worker
  m1_user ||--o| sys_user_credential : login
  m1_worker_profile ||--o{ m1_worker_skill : offers
  m1_service_item ||--o{ m1_worker_skill : requires
```

## 字段字典

同模块 REFERENCES 为物理外键，跨模块仅保存稳定标识，通过提供方核验。未出现 NOT NULL 且不属于主键的列可空。所有时间按上海业务日解释。表内列出列级声明，表后给出组合约束和索引。

### m1_user

平台账号

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `user_id` | M1 用户 | `VARCHAR(32) NOT NULL` |
| `role` | 身份 | `VARCHAR(8) NOT NULL` |
| `name` | 显示名称 | `VARCHAR(64) NOT NULL` |
| `phone` | 登录手机号 | `VARCHAR(32) NOT NULL` |
| `status` | 当前业务状态，合法取值见约束 | `VARCHAR(8) NOT NULL DEFAULT 'ACTIVE'` |

```sql
CONSTRAINT pk_m1_user PRIMARY KEY (user_id)
CONSTRAINT uk_m1_user_phone UNIQUE (phone)
CONSTRAINT uk_m1_user_id_role UNIQUE (user_id, role)
CONSTRAINT ck_m1_user_role CHECK (role IN ('ELDER', 'WORKER', 'ADMIN'))
CONSTRAINT ck_m1_user_status CHECK (status IN ('ACTIVE', 'PAUSED'))
```

### m1_elder_profile

老人档案

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `user_id` | M1 用户 | `VARCHAR(32) NOT NULL` |
| `user_role` | 绑定档案角色 | `VARCHAR(8) NOT NULL DEFAULT 'ELDER'` |
| `age` | 年龄 | `SMALLINT` |
| `address` | 上门住址 | `VARCHAR(255)` |
| `emergency_note` | 档案备注 | `TEXT` |

```sql
CONSTRAINT pk_m1_elder_profile PRIMARY KEY (user_id)
CONSTRAINT fk_m1_elder_user FOREIGN KEY (user_id, user_role)
REFERENCES m1_user (user_id, role)
CONSTRAINT ck_m1_elder_role CHECK (user_role = 'ELDER')
CONSTRAINT ck_m1_elder_age CHECK (age >= 0)
```

### m1_worker_profile

劳务档案

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `user_id` | M1 用户 | `VARCHAR(32) NOT NULL` |
| `user_role` | 绑定档案角色 | `VARCHAR(8) NOT NULL DEFAULT 'WORKER'` |
| `rating` | 一至五星 | `NUMERIC(3,2)` |
| `completed_orders` | 历史完单摘要 | `INTEGER` |
| `available_summary` | 可用时间说明，不参与匹配 | `TEXT` |

```sql
CONSTRAINT pk_m1_worker_profile PRIMARY KEY (user_id)
CONSTRAINT fk_m1_worker_user FOREIGN KEY (user_id, user_role)
REFERENCES m1_user (user_id, role)
CONSTRAINT ck_m1_worker_role CHECK (user_role = 'WORKER')
CONSTRAINT ck_m1_worker_rating CHECK (rating BETWEEN 1 AND 5)
CONSTRAINT ck_m1_worker_completed CHECK (completed_orders >= 0)
```

### m1_service_item

项目目录

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `service_id` | M1 服务项目 | `VARCHAR(32) NOT NULL` |
| `category` | 目录类别 | `VARCHAR(32) NOT NULL` |
| `name` | 显示名称 | `VARCHAR(64) NOT NULL` |
| `default_duration_min` | 目录默认分钟 | `INTEGER NOT NULL` |
| `hourly_rate` | 元每小时，预约表存报价快照 | `NUMERIC(10,2) NOT NULL` |
| `is_active` | 上架标记 | `BOOLEAN NOT NULL DEFAULT TRUE` |
| `description` | 服务说明 | `TEXT NOT NULL` |

```sql
CONSTRAINT pk_m1_service_item PRIMARY KEY (service_id)
CONSTRAINT ck_m1_service_category CHECK (category IN ('保洁整理', '衣物洗护', '居家做饭', '日常协助'))
CONSTRAINT ck_m1_service_duration CHECK (default_duration_min > 0)
CONSTRAINT ck_m1_service_hourly_rate CHECK (hourly_rate >= 0)
CONSTRAINT ck_m1_service_active CHECK (is_active IN (TRUE, FALSE))
```

### m1_worker_skill

技能映射

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `worker_id` | M1 劳务账号 | `VARCHAR(32) NOT NULL` |
| `service_id` | M1 服务项目 | `VARCHAR(32) NOT NULL` |

```sql
CONSTRAINT pk_m1_worker_skill PRIMARY KEY (worker_id, service_id)
CONSTRAINT fk_m1_skill_worker FOREIGN KEY (worker_id) REFERENCES m1_worker_profile (user_id)
CONSTRAINT fk_m1_skill_service FOREIGN KEY (service_id) REFERENCES m1_service_item (service_id)
```

### sys_user_credential

登录凭据

| 字段 | 含义 | SQL 声明 |
| --- | --- | --- |
| `user_id` | M1 用户 | `VARCHAR(32) PRIMARY KEY REFERENCES m1_user (user_id) ON DELETE CASCADE` |
| `password_hash` | BCrypt 摘要 | `VARCHAR(100) NOT NULL` |
| `updated_at` | 最近更改时刻 | `TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP` |

## 目录与技能索引

- ix_m1_user_role_status(role,status) 支持管理员分组过滤。
- ix_m1_service_active_category(is_active,category) 支持大厅有效服务读取。
- ix_m1_skill_service_worker(service_id,worker_id) 支持派单技能反查。
- m1_service_id_seq 从 6 开始，避免覆盖预置的 5 项服务。
