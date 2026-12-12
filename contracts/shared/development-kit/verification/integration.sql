-- 只在刚导入四份种子的临时库上运行。
BEGIN;
DO $$
BEGIN
 IF (SELECT count(*) FROM m3_work_order)<>5 OR (SELECT count(*) FROM m2_time_window_slot)<>10
 OR EXISTS (
 SELECT FROM m3_work_order o
 LEFT JOIN m1_user e ON e.user_id=o.elder_id AND e.role='ELDER'
 LEFT JOIN m1_user w ON w.user_id=o.worker_id AND w.role='WORKER'
 LEFT JOIN m3_fulfillment_record f USING(order_id)
 WHERE e.user_id IS NULL OR w.user_id IS NULL OR f.record_id IS NULL
 OR NOT EXISTS (SELECT FROM m2_availability a WHERE a.worker_id=o.worker_id AND a.service_date=o.service_date AND a.start_time<=o.start_time AND a.end_time>=o.end_time)
 OR (SELECT count(*) FROM m2_time_window_slot s WHERE s.visit_id=o.visit_id AND s.source_id=o.source_id AND s.source_type=o.source_type AND s.service_date=o.service_date AND s.start_time=o.start_time AND s.end_time=o.end_time AND s.status='LOCKED' AND s.owner_id=CASE s.owner_role WHEN 'ELDER' THEN o.elder_id ELSE o.worker_id END)<>2
 OR (SELECT sum(minutes) FROM m3_work_order_service os WHERE os.order_id=o.order_id) IS DISTINCT FROM extract(epoch FROM o.end_time-o.start_time)/60
 OR (o.source_type='RESERVATION' AND NOT EXISTS (SELECT FROM m2_assignment a JOIN m2_reservation r USING(reservation_id) WHERE a.assignment_id=o.visit_id AND r.reservation_id=o.source_id AND r.elder_id=o.elder_id AND a.worker_id=o.worker_id AND a.order_id=o.order_id AND (r.start_time,r.end_time,r.service_date)=(o.start_time,o.end_time,o.service_date)))
 OR (o.source_type='CONTRACT' AND NOT EXISTS (SELECT FROM m4_occurrence v JOIN m4_service_contract c USING(contract_id) JOIN m4_recurring_plan p USING(contract_id,plan_id) JOIN m4_recurring_plan_weekday d USING(plan_id) WHERE d.weekday=extract(isodow FROM o.service_date) AND (v.visit_id,v.contract_id,v.order_id,v.plan_id,v.service_date,c.elder_id,c.worker_id,p.start_time,p.end_time)=(o.visit_id,o.source_id,o.order_id,o.plan_id,o.service_date,o.elder_id,o.worker_id,o.start_time,o.end_time)))
 ) THEN RAISE EXCEPTION 'visit or resource mismatch'; END IF;
 IF EXISTS (
 SELECT FROM m3_work_order_service i JOIN m3_work_order o USING(order_id)
 LEFT JOIN m1_worker_skill k USING(worker_id,service_id)
 LEFT JOIN m1_service_item s USING(service_id)
 WHERE k.worker_id IS NULL OR i.service_name IS DISTINCT FROM s.name
 OR NOT EXISTS (SELECT FROM m2_reservation_service r WHERE r.reservation_id=o.source_id AND r.service_id=i.service_id AND r.minutes=i.minutes
 UNION ALL SELECT FROM m4_contract_service c WHERE c.plan_id=o.plan_id AND c.service_id=i.service_id AND c.minutes=i.minutes))
 OR (SELECT amount FROM m2_once_settlement b JOIN m3_work_order o USING(order_id,elder_id,worker_id) WHERE o.status='COMPLETED') IS DISTINCT FROM (SELECT round(sum(hourly_rate*minutes)/60,2) FROM m2_reservation_service WHERE reservation_id='R1')
 OR (SELECT amount FROM m4_period_settlement b JOIN m4_service_contract c USING(contract_id,elder_id,worker_id) WHERE b.status='PENDING') IS DISTINCT FROM 2800
 THEN RAISE EXCEPTION 'item or settlement mismatch'; END IF;
END $$;

-- ASCII 种子 ID 不含空格，规范 JSON 数组与 Java 契约顺序一致。
DO $$
BEGIN
 IF EXISTS (
  SELECT FROM m3_work_order o
  WHERE payload_hash <> encode(sha256(convert_to(replace(jsonb_build_array(
    source_type,source_id,visit_id,plan_id,elder_id,worker_id,service_date,
    to_char(start_time,'HH24:MI'),to_char(end_time,'HH24:MI'),
    (SELECT jsonb_agg(jsonb_build_array(service_id,minutes) ORDER BY service_id)
       FROM m3_work_order_service i WHERE i.order_id=o.order_id)
  )::text,' ',''),'UTF8')),'hex')
 ) THEN RAISE EXCEPTION 'seed digest mismatch'; END IF;
END $$;

-- 模拟退单重派的数据库边界。
CREATE TEMP TABLE draft AS SELECT * FROM m3_work_order WHERE order_id='O1';
UPDATE draft SET order_id='X',source_id='RX',visit_id='AX',idempotency_key='RESERVATION:AX',status='PENDING_VISIT';
INSERT INTO m3_work_order SELECT * FROM draft;
DO $$
BEGIN
 UPDATE draft SET order_id='Y',worker_id='U-WORKER-02',visit_id='AY',idempotency_key='RESERVATION:AY';
 BEGIN
   INSERT INTO m3_work_order SELECT * FROM draft;
   RAISE EXCEPTION 'two live orders';
 EXCEPTION WHEN unique_violation THEN NULL; END;
 UPDATE m3_work_order SET status='CANCELLED' WHERE order_id='X';
 INSERT INTO m3_work_order SELECT * FROM draft;
END $$;

-- 第一项已建单，第二项发生排他冲突。PL/pgSQL 子事务应回滚第一项和所有占用。
DO $$
BEGIN
 BEGIN
  INSERT INTO m4_service_contract VALUES ('CX','U-ELDER-02','U-WORKER-01','U-ELDER-02','QT','ACTIVE','2027-01-01','2027-01-31',NULL,now());
  INSERT INTO m4_recurring_plan VALUES ('PX','CX',1,'WEEKLY',NULL,'09:00','11:00','2027-01-01','2027-02-01','EFFECTIVE',2500);
  INSERT INTO m4_occurrence VALUES ('VX','CX','PX','2027-01-03','SCHEDULED','OX');
  INSERT INTO m2_time_window_slot VALUES
    ('EX','U-ELDER-02','ELDER','CONTRACT','CX','VX','LOCKED','2027-01-03','09:00','11:00'),
    ('WX','U-WORKER-01','WORKER','CONTRACT','CX','VX','LOCKED','2027-01-03','09:00','11:00');
  UPDATE draft SET order_id='OX',source_type='CONTRACT',source_id='CX',plan_id='PX',visit_id='VX',idempotency_key='CONTRACT:VX',service_date='2027-01-03',elder_id='U-ELDER-02',worker_id='U-WORKER-01';
  INSERT INTO m3_work_order SELECT * FROM draft;
  INSERT INTO m2_time_window_slot VALUES ('WY','U-WORKER-01','WORKER','CONTRACT','CX','VY','LOCKED','2027-01-04','09:00','11:00');
  RAISE EXCEPTION 'conflict missed';
 EXCEPTION WHEN exclusion_violation THEN NULL; END;
 IF EXISTS(SELECT FROM m2_time_window_slot WHERE source_id='CX') OR EXISTS(SELECT FROM m3_work_order WHERE source_id='CX') OR EXISTS(SELECT FROM m4_service_contract WHERE contract_id='CX') OR EXISTS(SELECT FROM m4_occurrence WHERE contract_id='CX') THEN RAISE EXCEPTION 'partial write'; END IF;
END $$;
ROLLBACK;
