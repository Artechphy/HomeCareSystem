BEGIN;
DO $$
BEGIN
  BEGIN
    UPDATE m2_reservation_service SET minutes=0 WHERE reservation_id='R1';
    RAISE EXCEPTION 'zero minutes accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    INSERT INTO m2_time_window_slot VALUES ('X','U-WORKER-01','WORKER','RESERVATION','RX','AX','LOCKED','2027-01-04','10:59','12:00');
    RAISE EXCEPTION 'overlap accepted';
  EXCEPTION WHEN exclusion_violation THEN NULL; END;
  INSERT INTO m2_time_window_slot VALUES ('Y','U-WORKER-01','WORKER','RESERVATION','RX','AX','LOCKED','2027-01-04','11:00','12:00');
  UPDATE m2_time_window_slot SET status='RELEASED' WHERE slot_id='Y';
  INSERT INTO m2_time_window_slot VALUES ('Z','U-WORKER-01','WORKER','RESERVATION','RY','AY','LOCKED','2027-01-04','11:00','12:00');
END $$;
ROLLBACK;
