#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# 不发布端口，不挂载已有数据库，退出时仅清理本次容器。
id=$(docker run -d --rm --network none -e POSTGRES_HOST_AUTH_METHOD=trust postgres:16-alpine)
tmp=$(mktemp -d)
trap 'docker rm -f "$id" >/dev/null; rm -rf "$tmp"' EXIT
docker cp database "$id:/db"
docker cp verification/integration.sql "$id:/integration.sql"
sql(){ docker exec "$id" psql -X -qAt -v ON_ERROR_STOP=1 -U postgres "$@"; }
for i in {1..90}; do
 if docker exec "$id" pg_isready -h 127.0.0.1 -U postgres >/dev/null; then break; fi
 sleep 1
done
sql -c 'select version()'
for mod in m1_platform m2_dispatch m3_fulfillment m4_contract; do
 sql -c "CREATE DATABASE $mod"
 for step in 01_schema 02_seed 03_verify_constraints; do
   sql -d "$mod" -f "/db/$mod/$step.sql"
 done
 echo "PASS isolated $mod"
done
sql -f /db/import.sql
sql -f /integration.sql
echo "PASS combined, references, payload hashes, reassign, rollback"
# 两个连接。在第一个事务持锁期间观测第二个后端确实等待。
docker exec -i "$id" psql -X -qAt -v ON_ERROR_STOP=1 -U postgres >"$tmp/a" 2>&1 <<'SQL' &
BEGIN;
INSERT INTO m2_time_window_slot VALUES ('L1','U-WORKER-02','WORKER','CONTRACT','C5','V5','LOCKED','2027-01-11','09:00','11:00');
SELECT pg_sleep(4);
COMMIT;
SQL
a=$!
for i in {1..40}; do
 [[ $(sql -c "select count(*) from pg_stat_activity where wait_event='PgSleep'") == 1 ]] && break
 sleep .05
done
sql -c "INSERT INTO m2_time_window_slot VALUES ('L2','U-WORKER-02','WORKER','RESERVATION','R5','A5','LOCKED','2027-01-11','10:59','12:00')" >"$tmp/b" 2>&1 &
b=$!
blocked=0
for i in {1..30}; do
 if [[ $(sql -c "select count(*) from pg_stat_activity where cardinality(pg_blocking_pids(pid))>0") == 1 ]]; then blocked=1; break; fi
 sleep .05
done
wait "$a" || { cat "$tmp/a"; exit 1; }
if wait "$b"; then echo 'Double booking'; exit 1; fi
grep -q 'exclusion constraint' "$tmp/b" || { cat "$tmp/b"; exit 1; }
[[ $blocked == 1 && $(sql -c "select count(*) from m2_time_window_slot where slot_id in ('L1','L2')") == 1 ]]
echo 'PASS two concurrent sessions, one lock committed'
