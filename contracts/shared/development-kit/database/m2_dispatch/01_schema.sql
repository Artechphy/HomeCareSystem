-- PostgreSQL 16 · 空库导入 · 上海时间
BEGIN;
SET LOCAL TIME ZONE 'Asia/Shanghai';
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- 劳务发布的单日可接单时段
CREATE TABLE m2_availability (
    availability_id varchar(32) PRIMARY KEY,
    worker_id varchar(32) NOT NULL,
    service_date date NOT NULL,
    start_time time NOT NULL,
    end_time time NOT NULL,
    CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0),
    EXCLUDE USING gist (worker_id WITH =, tsrange(service_date+start_time, service_date+end_time,'[)') WITH &&)
);


-- 临时预约及提交防重
CREATE TABLE m2_reservation (
    reservation_id varchar(32) PRIMARY KEY,
    elder_id varchar(32) NOT NULL,
    request_id varchar(32) NOT NULL,
    status varchar(32) CHECK (status IN ('PENDING_MATCH', 'MATCHED', 'NO_CANDIDATE', 'CANCELLED', 'FINISHED')) NOT NULL,
    note text,
    created_at timestamptz DEFAULT now() NOT NULL,
    service_date date NOT NULL,
    start_time time NOT NULL,
    end_time time NOT NULL,
    UNIQUE(elder_id,request_id),
    CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0)
);
CREATE INDEX ix_m2_elder_day ON m2_reservation(elder_id,service_date);

-- 每项服务的时长与锁定时薪
CREATE TABLE m2_reservation_service (
    reservation_id varchar(32) REFERENCES m2_reservation NOT NULL,
    service_id varchar(32) NOT NULL,
    minutes int CHECK (minutes BETWEEN 1 AND 1439) NOT NULL,
    hourly_rate numeric(10,2) CHECK (hourly_rate>=0) NOT NULL,
    PRIMARY KEY(reservation_id,service_id)
);


-- 每次指派独立留痕，退单不覆盖
CREATE TABLE m2_assignment (
    assignment_id varchar(32) PRIMARY KEY,
    reservation_id varchar(32) REFERENCES m2_reservation NOT NULL,
    worker_id varchar(32) NOT NULL,
    score numeric(6,3) CHECK (score BETWEEN 0 AND 100) NOT NULL,
    reason text NOT NULL,
    status varchar(32) CHECK (status IN ('ACTIVE', 'RETURNED', 'CANCELLED', 'FINISHED')) NOT NULL,
    order_id varchar(32) UNIQUE,
    created_at timestamptz DEFAULT now() NOT NULL,
    ended_at timestamptz,
    end_reason text,
    UNIQUE(reservation_id,worker_id)
);
CREATE UNIQUE INDEX uk_m2_current ON m2_assignment(reservation_id) WHERE status IN ('ACTIVE','FINISHED');

-- 每次访问为双方各锁一行，跨轨统一排他
CREATE TABLE m2_time_window_slot (
    slot_id varchar(32) PRIMARY KEY,
    owner_id varchar(32) NOT NULL,
    owner_role varchar(32) CHECK (owner_role IN ('ELDER', 'WORKER')) NOT NULL,
    source_type varchar(32) CHECK (source_type IN ('RESERVATION', 'CONTRACT')) NOT NULL,
    source_id varchar(32) NOT NULL,
    visit_id varchar(32) NOT NULL,
    status varchar(32) CHECK (status IN ('LOCKED', 'RELEASED')) NOT NULL,
    service_date date NOT NULL,
    start_time time NOT NULL,
    end_time time NOT NULL,
    CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0),
    UNIQUE(source_type,visit_id,owner_role),
    EXCLUDE USING gist (owner_id WITH =, tsrange(service_date+start_time,service_date+end_time,'[)') WITH &&) WHERE (status='LOCKED')
);
CREATE INDEX ix_m2_source ON m2_time_window_slot(source_type,source_id,service_date);

-- 按次结算，仅临时履约
CREATE TABLE m2_once_settlement (
    order_id varchar(32) UNIQUE NOT NULL,
    assignment_id varchar(32) UNIQUE REFERENCES m2_assignment NOT NULL,
    elder_id varchar(32) NOT NULL,
    worker_id varchar(32) NOT NULL,
    settlement_id varchar(32) PRIMARY KEY,
    period_label text NOT NULL,
    amount numeric(10,2) CHECK (amount>=0) NOT NULL,
    status varchar(32) CHECK (status IN ('PENDING', 'RECORDED', 'ADJUSTED')) NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    reviewer_id varchar(32),
    review_note text,
    reviewed_at timestamptz,
    quoted_amount numeric(10,2) CHECK (quoted_amount>=0) NOT NULL,
    CHECK (elder_id <> worker_id),
    CHECK ((status='ADJUSTED' AND reviewer_id IS NOT NULL AND length(trim(coalesce(review_note,'')))>0 AND reviewed_at IS NOT NULL) OR (status<>'ADJUSTED' AND amount=quoted_amount))
);
COMMIT;
