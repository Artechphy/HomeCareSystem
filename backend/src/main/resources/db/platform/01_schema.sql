-- M1 PostgreSQL 16 建表脚本。先在空库执行本文件，再执行 02_seed.sql。
-- 各脚本均在事务中执行。现有数据库若已导入旧草案，应按差异迁移。

BEGIN;

-- 三端共用账号。保留 Mock 的字符串标识和联系电话格式。
CREATE TABLE m1_user (
    user_id VARCHAR(32) NOT NULL,
    role VARCHAR(8) NOT NULL,
    name VARCHAR(64) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    status VARCHAR(8) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_m1_user PRIMARY KEY (user_id),
    CONSTRAINT uk_m1_user_phone UNIQUE (phone),
    -- 供档案的角色一致性复合外键引用。
    CONSTRAINT uk_m1_user_id_role UNIQUE (user_id, role),
    CONSTRAINT ck_m1_user_role CHECK (role IN ('ELDER', 'WORKER', 'ADMIN')),
    CONSTRAINT ck_m1_user_status CHECK (status IN ('ACTIVE', 'PAUSED'))
);

-- 老人专属档案。角色常量与复合外键阻止错挂管理员或劳务账号。
CREATE TABLE m1_elder_profile (
    user_id VARCHAR(32) NOT NULL,
    user_role VARCHAR(8) NOT NULL DEFAULT 'ELDER',
    age SMALLINT,
    address VARCHAR(255),
    emergency_note TEXT,
    CONSTRAINT pk_m1_elder_profile PRIMARY KEY (user_id),
    CONSTRAINT fk_m1_elder_user FOREIGN KEY (user_id, user_role)
        REFERENCES m1_user (user_id, role),
    CONSTRAINT ck_m1_elder_role CHECK (user_role = 'ELDER'),
    CONSTRAINT ck_m1_elder_age CHECK (age >= 0)
);

-- 劳务人员档案。评价与完单数为展示摘要，可用时间文字不参与资源锁。
CREATE TABLE m1_worker_profile (
    user_id VARCHAR(32) NOT NULL,
    user_role VARCHAR(8) NOT NULL DEFAULT 'WORKER',
    rating NUMERIC(3,2),
    completed_orders INTEGER,
    available_summary TEXT,
    CONSTRAINT pk_m1_worker_profile PRIMARY KEY (user_id),
    CONSTRAINT fk_m1_worker_user FOREIGN KEY (user_id, user_role)
        REFERENCES m1_user (user_id, role),
    CONSTRAINT ck_m1_worker_role CHECK (user_role = 'WORKER'),
    CONSTRAINT ck_m1_worker_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_m1_worker_completed CHECK (completed_orders >= 0)
);

-- 服务大厅目录。建议时长以分钟计，参考时薪以元计，停用保留原标识。
CREATE TABLE m1_service_item (
    service_id VARCHAR(32) NOT NULL,
    category VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    default_duration_min INTEGER NOT NULL,
    hourly_rate NUMERIC(10,2) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    description TEXT NOT NULL,
    CONSTRAINT pk_m1_service_item PRIMARY KEY (service_id),
    CONSTRAINT ck_m1_service_category CHECK (category IN ('保洁整理', '衣物洗护', '居家做饭', '日常协助')),
    CONSTRAINT ck_m1_service_duration CHECK (default_duration_min > 0),
    CONSTRAINT ck_m1_service_hourly_rate CHECK (hourly_rate >= 0),
    CONSTRAINT ck_m1_service_active CHECK (is_active IN (TRUE, FALSE))
);

-- 劳务人员与服务项目的多对多技能关系，复合主键防止重复登记。
CREATE TABLE m1_worker_skill (
    worker_id VARCHAR(32) NOT NULL,
    service_id VARCHAR(32) NOT NULL,
    CONSTRAINT pk_m1_worker_skill PRIMARY KEY (worker_id, service_id),
    CONSTRAINT fk_m1_skill_worker FOREIGN KEY (worker_id) REFERENCES m1_worker_profile (user_id),
    CONSTRAINT fk_m1_skill_service FOREIGN KEY (service_id) REFERENCES m1_service_item (service_id)
);

-- 分角色与账号状态查询，以及大厅上架项目的分类浏览。
CREATE INDEX ix_m1_user_role_status ON m1_user (role, status);
CREATE INDEX ix_m1_service_active_category ON m1_service_item (is_active, category);
-- 主键支持按人员查技能，反向索引支持按服务查有此技能的人员。
CREATE INDEX ix_m1_skill_service_worker ON m1_worker_skill (service_id, worker_id);

-- M1 服务目录的并发安全编号。前五个编号保留给课程样张。
CREATE SEQUENCE m1_service_id_seq AS BIGINT START WITH 6;

-- 凭证独立存储，仅供认证流程读取。
CREATE TABLE sys_user_credential (
    user_id VARCHAR(32) PRIMARY KEY REFERENCES m1_user (user_id) ON DELETE CASCADE,
    password_hash VARCHAR(100) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMIT;
