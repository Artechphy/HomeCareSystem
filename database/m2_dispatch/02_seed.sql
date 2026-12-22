BEGIN;
SET LOCAL TIME ZONE 'Asia/Shanghai';
INSERT INTO m2_availability
SELECT 'AV-'||w||'-'||d::date, 'U-WORKER-0'||w,d::date,'08:00','18:00'
FROM generate_series(1,3) w CROSS JOIN
(VALUES ('2026-12-07'),('2027-01-04'),('2027-01-11'),('2027-01-18'),('2027-01-25')) days(d);
INSERT INTO m2_reservation VALUES
('R1','U-ELDER-01','Q1','FINISHED','保洁和洗护','2026-12-05','2026-12-07','09:00','11:00'),
('R2','U-ELDER-02','Q2','NO_CANDIDATE','可重试','2026-12-10','2027-01-04','07:00','08:00');
INSERT INTO m2_reservation_service VALUES ('R1','SVC-01',80,45),('R1','SVC-02',40,40),('R2','SVC-01',60,45);
INSERT INTO m2_assignment VALUES
('A1','R1','U-WORKER-01',60,'首次合作，技能齐备','FINISHED','O1','2026-12-05','2026-12-07 11:05','已确认');
INSERT INTO m2_time_window_slot
SELECT p||v,u,r,s,k,v,'LOCKED',d::date,'09:00','11:00'
FROM (VALUES ('E','U-ELDER-01','ELDER'),('W','U-WORKER-01','WORKER')) people(p,u,r)
CROSS JOIN (VALUES ('RESERVATION','R1','A1','2026-12-07'),
 ('CONTRACT','C1','V1','2027-01-04'),('CONTRACT','C1','V2','2027-01-11'),
 ('CONTRACT','C1','V3','2027-01-18'),('CONTRACT','C1','V4','2027-01-25')) visits(s,k,v,d);
INSERT INTO m2_once_settlement(order_id,assignment_id,elder_id,worker_id,settlement_id,period_label,amount,status,created_at,quoted_amount)
VALUES ('O1','A1','U-ELDER-01','U-WORKER-01','B1','2026-12-07 按次',86.67,'RECORDED','2026-12-07 11:05',86.67);
COMMIT;
