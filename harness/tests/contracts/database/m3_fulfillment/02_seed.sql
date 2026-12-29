BEGIN;
SET LOCAL TIME ZONE 'Asia/Shanghai';
-- 按 02-cross-module-flows.md 中的规范数组生成 SHA-256。
INSERT INTO m3_work_order(order_id,source_type,source_id,visit_id,plan_id,idempotency_key,payload_hash,status,created_at,elder_id,worker_id,service_date,start_time,end_time)
SELECT o,s,k,v,p,s||':'||v,digest_hex,st,ct::timestamptz,'U-ELDER-01','U-WORKER-01',d::date,'09:00','11:00'
FROM (VALUES
 ('O1','RESERVATION','R1','A1',NULL,'COMPLETED','2026-12-05','2026-12-07','58e601ffbc3fada0f087d6b1e872f829a3c8a0e293b4db4bec68f75afbfab4e9'),
 ('O2','CONTRACT','C1','V1','P1','PENDING_VISIT','2026-12-10','2027-01-04','d434e2636dc750caf63b5c4e52e33686c95e02119431d3d94a0795da00e852fb'),
 ('O3','CONTRACT','C1','V2','P1','PENDING_VISIT','2026-12-10','2027-01-11','09d7c8880984c0da80706606b9eeb1eb1bc2a85fabb5d4776dde82aed1ff87a1'),
 ('O4','CONTRACT','C1','V3','P1','PENDING_VISIT','2026-12-10','2027-01-18','45838a2bd537bc41bae1f93664cb99e4a04f3d2db72d9a88e106f1ee8c3e5053'),
 ('O5','CONTRACT','C1','V4','P1','PENDING_VISIT','2026-12-10','2027-01-25','7fc22f965bdf5f1f2e7847185ed9f6a0655d742d9ef72bc31425fd752ad9ab5a')
) visits(o,s,k,v,p,st,ct,d,digest_hex);
INSERT INTO m3_work_order_service SELECT order_id,i,m,n FROM m3_work_order CROSS JOIN
(VALUES ('SVC-01',80,'居家日常保洁'),('SVC-02',40,'衣物清洗与晾晒收纳')) items(i,m,n);
INSERT INTO m3_fulfillment_record(record_id,order_id) SELECT 'F'||order_id,order_id FROM m3_work_order;
UPDATE m3_fulfillment_record SET checkin_at='2026-12-07 09:00',checkout_at='2026-12-07 11:00',
actual_minutes=120,summary='完成清洁、洗护',confirmed_at='2026-12-07 11:05' WHERE order_id='O1';
INSERT INTO m3_transition SELECT 'E'||order_id,order_id,NULL,'PENDING_VISIT','SYSTEM','建单',created_at FROM m3_work_order;
INSERT INTO m3_transition VALUES
('T1','O1','PENDING_VISIT','IN_SERVICE','U-WORKER-01','服务码签到','2026-12-07 09:00'),
('T2','O1','IN_SERVICE','PENDING_CONFIRM','U-WORKER-01','签退','2026-12-07 11:00'),
('T3','O1','PENDING_CONFIRM','COMPLETED','U-ELDER-01','确认','2026-12-07 11:05');
INSERT INTO m3_rating VALUES ('O1',5,'满意','2026-12-07 11:06');
COMMIT;
