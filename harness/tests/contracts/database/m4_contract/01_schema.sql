-- PostgreSQL 16 · 空库导入 · 上海时间
BEGIN;
SET LOCAL TIME ZONE 'Asia/Shanghai';
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- 固定双方的有限期合同
CREATE TABLE m4_service_contract (
    contract_id varchar(32) PRIMARY KEY,
    elder_id varchar(32) NOT NULL,
    worker_id varchar(32) NOT NULL,
    initiator_id varchar(32) NOT NULL,
    request_id varchar(32) NOT NULL,
    status varchar(32) CHECK (status IN ('PENDING_CONFIRM', 'ACTIVE', 'PAUSED', 'TERMINATED', 'EXPIRED', 'REJECTED')) NOT NULL,
    start_date date NOT NULL,
    end_date date NOT NULL,
    renewed_from varchar(32) REFERENCES m4_service_contract,
    created_at timestamptz DEFAULT now() NOT NULL,
    CHECK (elder_id <> worker_id),
    CHECK (initiator_id IN (elder_id,worker_id) AND end_date>=start_date),
    UNIQUE(initiator_id,request_id)
);
CREATE INDEX ix_m4_parties ON m4_service_contract(worker_id,elder_id,status);

-- 不可变条款版本，生效区间左闭右开
CREATE TABLE m4_recurring_plan (
    plan_id varchar(32) PRIMARY KEY,
    contract_id varchar(32) REFERENCES m4_service_contract NOT NULL,
    version_no int CHECK(version_no>0) NOT NULL,
    frequency varchar(32) CHECK (frequency IN ('WEEKLY', 'MONTHLY')) NOT NULL,
    month_day int CHECK(month_day BETWEEN 1 AND 31),
    start_time time NOT NULL,
    end_time time NOT NULL,
    effective_from date NOT NULL,
    effective_to date NOT NULL,
    status varchar(32) CHECK (status IN ('PROPOSED', 'EFFECTIVE', 'SUPERSEDED', 'REJECTED')) NOT NULL,
    monthly_salary numeric(10,2) CHECK (monthly_salary>=0) NOT NULL,
    UNIQUE(contract_id,version_no),
    UNIQUE(contract_id,plan_id),
    CHECK ((frequency='MONTHLY')=(month_day IS NOT NULL)),
    CHECK (effective_from < effective_to AND start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0),
    EXCLUDE USING gist (contract_id WITH =, daterange(effective_from,effective_to,'[)') WITH &&) WHERE (status='EFFECTIVE')
);


-- 周规则指定 ISO 星期
CREATE TABLE m4_recurring_plan_weekday (
    plan_id varchar(32) REFERENCES m4_recurring_plan NOT NULL,
    weekday int CHECK(weekday BETWEEN 1 AND 7) NOT NULL,
    PRIMARY KEY(plan_id,weekday)
);


-- 按版本保存约定的服务分钟数
CREATE TABLE m4_contract_service (
    plan_id varchar(32) REFERENCES m4_recurring_plan NOT NULL,
    service_id varchar(32) NOT NULL,
    minutes int CHECK (minutes BETWEEN 1 AND 1439) NOT NULL,
    PRIMARY KEY(plan_id,service_id)
);


-- 双方确认的签约、变更或暂停等请求
CREATE TABLE m4_change (
    change_id varchar(32) PRIMARY KEY,
    contract_id varchar(32) REFERENCES m4_service_contract NOT NULL,
    plan_id varchar(32) NOT NULL,
    kind varchar(32) CHECK (kind IN ('SIGN', 'AMEND', 'PAUSE', 'RESUME', 'LEAVE', 'TERMINATE')) NOT NULL,
    effective_date date NOT NULL,
    proposer_id varchar(32) NOT NULL,
    reason text NOT NULL,
    status varchar(32) CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')) NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    FOREIGN KEY(contract_id,plan_id) REFERENCES m4_recurring_plan(contract_id,plan_id)
);
CREATE UNIQUE INDEX uk_m4_pending ON m4_change(contract_id) WHERE status='PENDING';

-- 参与方对特定请求的不可覆盖决定
CREATE TABLE m4_confirmation (
    change_id varchar(32) REFERENCES m4_change NOT NULL,
    actor_id varchar(32) NOT NULL,
    approved boolean NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    PRIMARY KEY(change_id,actor_id)
);


-- 展开后每次上门的稳定标识
CREATE TABLE m4_occurrence (
    visit_id varchar(32) PRIMARY KEY,
    contract_id varchar(32) REFERENCES m4_service_contract NOT NULL,
    plan_id varchar(32) NOT NULL,
    service_date date NOT NULL,
    status varchar(32) CHECK (status IN ('SCHEDULED', 'CANCELLED', 'FINISHED')) NOT NULL,
    order_id varchar(32) UNIQUE,
    FOREIGN KEY(contract_id,plan_id) REFERENCES m4_recurring_plan(contract_id,plan_id),
    UNIQUE(plan_id,service_date)
);
CREATE UNIQUE INDEX uk_m4_live_day ON m4_occurrence(contract_id,service_date) WHERE status<>'CANCELLED';

-- 按自然月记录固定薪资与履约差异
CREATE TABLE m4_period_settlement (
    contract_id varchar(32) REFERENCES m4_service_contract NOT NULL,
    elder_id varchar(32) NOT NULL,
    worker_id varchar(32) NOT NULL,
    settlement_id varchar(32) PRIMARY KEY,
    period_label text NOT NULL,
    amount numeric(10,2) CHECK (amount>=0) NOT NULL,
    status varchar(32) CHECK (status IN ('PENDING', 'RECORDED', 'ADJUSTED')) NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    base_amount numeric(10,2) CHECK (base_amount>=0) NOT NULL,
    period_start date NOT NULL,
    period_end date NOT NULL,
    differences jsonb NOT NULL,
    CHECK (elder_id <> worker_id),
    UNIQUE(contract_id,period_start,period_end),
    CHECK (extract(day FROM period_start)=1 AND period_end=(period_start+interval '1 month')::date),
    CHECK (jsonb_typeof(differences)='array'),
    CHECK (status='ADJUSTED' OR amount=base_amount)
);


-- 薪资复核台账，确认原额也留痕
CREATE TABLE m4_adjustment (
    adjustment_id varchar(32) PRIMARY KEY,
    settlement_id varchar(32) REFERENCES m4_period_settlement NOT NULL,
    reviewer_id varchar(32) NOT NULL,
    reason text CHECK(length(trim(reason))>0) NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    old_amount numeric(10,2) CHECK (old_amount>=0) NOT NULL,
    new_amount numeric(10,2) CHECK (new_amount>=0) NOT NULL
);
COMMIT;
