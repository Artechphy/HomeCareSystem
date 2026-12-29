-- PostgreSQL 16 · 空库导入 · 上海时间
BEGIN;
SET LOCAL TIME ZONE 'Asia/Shanghai';

-- 统一工单及来源快照
CREATE TABLE m3_work_order (
    order_id varchar(32) PRIMARY KEY,
    source_type varchar(32) CHECK (source_type IN ('RESERVATION', 'CONTRACT')) NOT NULL,
    source_id varchar(32) NOT NULL,
    visit_id varchar(32) NOT NULL,
    plan_id varchar(32),
    idempotency_key varchar(80) UNIQUE NOT NULL,
    payload_hash char(64) NOT NULL,
    status varchar(32) CHECK (status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED')) NOT NULL,
    code_digest text,
    code_expires_at timestamptz,
    failed_attempts int DEFAULT 0 CHECK(failed_attempts>=0) NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    elder_id varchar(32) NOT NULL,
    worker_id varchar(32) NOT NULL,
    service_date date NOT NULL,
    start_time time NOT NULL,
    end_time time NOT NULL,
    CHECK (elder_id <> worker_id),
    CHECK (start_time < end_time AND end_time < time '24:00' AND extract(second FROM start_time)=0 AND extract(second FROM end_time)=0),
    CHECK ((source_type='CONTRACT')=(plan_id IS NOT NULL)),
    CHECK (idempotency_key=source_type||':'||visit_id),
    UNIQUE(source_type,visit_id),
    CHECK ((code_digest IS NULL)=(code_expires_at IS NULL) AND (status='PENDING_VISIT' OR code_digest IS NULL))
);
CREATE UNIQUE INDEX uk_m3_reservation_live ON m3_work_order(source_id) WHERE source_type='RESERVATION' AND status<>'CANCELLED';
CREATE INDEX ix_m3_worker_day ON m3_work_order(worker_id,service_date);
CREATE INDEX ix_m3_elder_day ON m3_work_order(elder_id,service_date);
CREATE INDEX ix_m3_source ON m3_work_order(source_type,source_id);

-- 上门内容快照
CREATE TABLE m3_work_order_service (
    order_id varchar(32) REFERENCES m3_work_order NOT NULL,
    service_id varchar(32) NOT NULL,
    minutes int CHECK (minutes BETWEEN 1 AND 1439) NOT NULL,
    service_name text NOT NULL,
    PRIMARY KEY(order_id,service_id)
);


-- 工单创建时同步初始化，按工单唯一
CREATE TABLE m3_fulfillment_record (
    record_id varchar(32) PRIMARY KEY,
    order_id varchar(32) UNIQUE REFERENCES m3_work_order NOT NULL,
    checkin_at timestamptz,
    checkout_at timestamptz,
    actual_minutes int CHECK(actual_minutes>=0),
    summary text,
    confirmed_at timestamptz,
    CHECK (checkout_at IS NULL OR (checkin_at IS NOT NULL AND checkout_at>=checkin_at AND length(trim(coalesce(summary,'')))>0)),
    CHECK ((checkout_at IS NULL)=(actual_minutes IS NULL)),
    CHECK (actual_minutes=floor(extract(epoch FROM checkout_at-checkin_at)/60)),
    CHECK (confirmed_at IS NULL OR (checkout_at IS NOT NULL AND confirmed_at>=checkout_at))
);


-- 工单状态审计，仅追加
CREATE TABLE m3_transition (
    event_id varchar(32) PRIMARY KEY,
    order_id varchar(32) REFERENCES m3_work_order NOT NULL,
    from_status varchar(32) CHECK (from_status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED')),
    to_status varchar(32) CHECK (to_status IN ('PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION', 'COMPLETED', 'CANCELLED', 'TERMINATED')) NOT NULL,
    actor_id varchar(32) NOT NULL,
    reason text NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL
);
CREATE INDEX ix_m3_events ON m3_transition(order_id,created_at);

-- 异常事实与审核轨迹
CREATE TABLE m3_exception (
    case_id varchar(32) PRIMARY KEY,
    order_id varchar(32) REFERENCES m3_work_order NOT NULL,
    kind varchar(32) CHECK (kind IN ('LATE', 'ABSENT', 'MISSED', 'OVERTIME', 'INCOMPLETE', 'DISPUTE')) NOT NULL,
    reported_by varchar(32) NOT NULL,
    reason text NOT NULL,
    created_at timestamptz DEFAULT now() NOT NULL,
    decision varchar(32) CHECK (decision IN ('TO_CONFIRM', 'TERMINATE')),
    reviewer_id varchar(32),
    review_note text,
    reviewed_at timestamptz,
    CHECK (num_nonnulls(decision,reviewer_id,review_note,reviewed_at) IN (0,4))
);
CREATE UNIQUE INDEX uk_m3_open_case ON m3_exception(order_id) WHERE decision IS NULL;

-- 完成后每单一次评价
CREATE TABLE m3_rating (
    order_id varchar(32) PRIMARY KEY REFERENCES m3_work_order,
    rating smallint CHECK(rating BETWEEN 1 AND 5) NOT NULL,
    comment text,
    created_at timestamptz DEFAULT now() NOT NULL
);
COMMIT;
