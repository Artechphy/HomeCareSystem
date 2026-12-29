-- 从已导入 M1 DDL 和种子的 PostgreSQL 16 库运行。
-- psql -X -v ON_ERROR_STOP=1 -f harness/tests/database/platform/03_verify_constraints.sql
BEGIN;

DO $verify$
DECLARE
    test_case record;
    actual_constraint text;
BEGIN
    IF current_setting('server_version_num')::integer / 10000 <> 16 THEN
        RAISE EXCEPTION 'M1 constraint verification requires PostgreSQL 16';
    END IF;

    FOR test_case IN
        SELECT * FROM (VALUES
            ('老人档案角色外键', 'fk_m1_elder_user',
             $sql$INSERT INTO m1_elder_profile (user_id) VALUES ('U-WORKER-01')$sql$),
            ('劳务档案角色外键', 'fk_m1_worker_user',
             $sql$INSERT INTO m1_worker_profile (user_id) VALUES ('U-ELDER-01')$sql$),
            ('已有档案的账号角色一致性', 'fk_m1_worker_user',
             $sql$UPDATE m1_user SET role = 'ELDER' WHERE user_id = 'U-WORKER-01'$sql$),
            ('非法账号角色', 'ck_m1_user_role',
             $sql$UPDATE m1_user SET role = 'FAMILY' WHERE user_id = 'U-ADMIN-01'$sql$),
            ('非法账号状态', 'ck_m1_user_status',
             $sql$UPDATE m1_user SET status = 'DELETED' WHERE user_id = 'U-ADMIN-01'$sql$),
            ('非法服务分类', 'ck_m1_service_category',
             $sql$UPDATE m1_service_item SET category = '未知分类' WHERE service_id = 'SVC-01'$sql$),
            ('负时长', 'ck_m1_service_duration',
             $sql$UPDATE m1_service_item SET default_duration_min = -1 WHERE service_id = 'SVC-01'$sql$),
            ('负单价', 'ck_m1_service_hourly_rate',
             $sql$UPDATE m1_service_item SET hourly_rate = -1 WHERE service_id = 'SVC-01'$sql$),
            ('重复手机号', 'uk_m1_user_phone',
             $sql$INSERT INTO m1_user (user_id, role, name, phone) VALUES ('U-TEST-DUP','ADMIN','测试','135-0000-0001')$sql$),
            ('重复劳务技能', 'pk_m1_worker_skill',
             $sql$INSERT INTO m1_worker_skill VALUES ('U-WORKER-01', 'SVC-01')$sql$),
            ('不存在的技能项目外键', 'fk_m1_skill_service',
             $sql$INSERT INTO m1_worker_skill VALUES ('U-WORKER-01', 'SVC-UNKNOWN')$sql$),
            ('凭证账号外键', 'sys_user_credential_user_id_fkey',
             $sql$INSERT INTO sys_user_credential (user_id, password_hash) VALUES ('U-UNKNOWN','test')$sql$)
        ) AS cases(label, constraint_name, sql_text)
    LOOP
        BEGIN
            EXECUTE test_case.sql_text;
            RAISE EXCEPTION 'Expected database to reject %', test_case.label;
        EXCEPTION WHEN check_violation OR unique_violation OR foreign_key_violation THEN
            GET STACKED DIAGNOSTICS actual_constraint = CONSTRAINT_NAME;
            IF actual_constraint IS DISTINCT FROM test_case.constraint_name THEN
                RAISE EXCEPTION '% raised %, expected %',
                    test_case.label, actual_constraint, test_case.constraint_name;
            END IF;
            RAISE NOTICE 'PASS % (%).', test_case.label, actual_constraint;
        END;
    END LOOP;

    DELETE FROM m1_user WHERE user_id = 'U-ADMIN-01';
    IF NOT FOUND OR EXISTS (SELECT 1 FROM sys_user_credential WHERE user_id = 'U-ADMIN-01') THEN
        RAISE EXCEPTION 'Expected credentials to cascade on user deletion';
    END IF;
    RAISE NOTICE 'PASS 凭证级联删除。';
END;
$verify$;

ROLLBACK;
