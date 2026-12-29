BEGIN;
DO $$
BEGIN
  BEGIN
    UPDATE m4_recurring_plan SET month_day=31 WHERE plan_id='P1';
    RAISE EXCEPTION 'monthly field in weekly rule';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    UPDATE m4_period_settlement SET amount=2000 WHERE settlement_id='B2';
    RAISE EXCEPTION 'unreviewed deduction';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    INSERT INTO m4_occurrence VALUES ('BAD','C1','P1','2027-01-04','SCHEDULED',NULL);
    RAISE EXCEPTION 'duplicate visit';
  EXCEPTION WHEN unique_violation THEN NULL; END;
END $$;
ROLLBACK;
