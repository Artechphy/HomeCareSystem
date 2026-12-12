BEGIN;
DO $$
BEGIN
  BEGIN
    UPDATE m3_work_order SET plan_id=NULL WHERE order_id='O2';
    RAISE EXCEPTION 'invalid source accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    UPDATE m3_fulfillment_record SET actual_minutes=99 WHERE order_id='O1';
    RAISE EXCEPTION 'invalid duration accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    INSERT INTO m3_fulfillment_record(record_id,order_id) VALUES ('BAD','O1');
    RAISE EXCEPTION 'second record accepted';
  EXCEPTION WHEN unique_violation THEN NULL; END;
END $$;
ROLLBACK;
