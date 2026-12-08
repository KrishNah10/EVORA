# EVORA — Flyway V8 Database Migration Readiness & Rollback Runbook

- **Target Migration:** `backend/src/main/resources/db/migration/V8__offline_sync_cursor_and_idempotency.sql`
- **SHA-256 Checksum:** `A5A3F0A1E2FA04039251C1B105BEB6439CDA0B30DAC382201E4F6E89FFE61302`
- **Current Local `evora_dev` Baseline:** Flyway **V7** (`7 seed tata mahindra battery spec catalog`) — **DO NOT APPLY V8 TO `evora_dev` WITHOUT EXPLICIT OWNER AUTHORIZATION**
- **Target Database Engine:** PostgreSQL 17 (`postgres:17-alpine`)
- **Non-Destructive Status on `evora_dev`:** Verified untouched at V7 prior to Phase 4 acceptance (`0` rows in user tables, `30` seeded rows in `vehicle_battery_specs`).

---

## 1. Exact Scope of Flyway `V8`

1. **New tables (`evora` schema):**
   - `evora.user_sync_state (user_id PK FK -> user_profiles ON DELETE CASCADE, last_change_seq, min_available_change_seq, updated_at)`
   - `evora.sync_change_log ((user_id, change_seq) PK, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)` + covering index `idx_sync_change_log_user_entity`
2. **Altered existing user-owned tables:**
   - Adds `change_seq bigint NOT NULL DEFAULT 1` + `CHECK (change_seq >= 1)` on all 6 user-owned tables (`user_profiles`, `vehicles`, `journeys`, `journey_routes`, `charging_sessions`, `battery_consumption_records`).
   - Adds `create_payload_hash varchar(64)` + lowercase SHA-256 regex constraint on the 4 client-idempotent tables (`vehicles`, `journeys`, `journey_routes`, `charging_sessions`).
3. **Deterministic backfill block (`DO $$ ... END $$`):**
   - Iterates existing `user_profiles` ordered by `(created_at, id)` and backfills `change_seq` and `sync_change_log` entries in parent-before-child dependency order (`USER_PROFILE` -> `VEHICLE` -> `JOURNEY` -> `JOURNEY_ROUTE` -> `CHARGING_SESSION` -> `BATTERY_RECORD`), initializing `user_sync_state`.
4. **PL/pgSQL functions and triggers (19 triggers across 6 tables):**
   - `evora.next_user_change_seq(uuid)` acquires a transaction-scoped row lock on `evora.user_sync_state` held until commit/rollback so concurrent per-user transactions serialize and cannot create snapshot-inversion gaps.
   - `evora.sync_journeys_before_delete()` / `evora.sync_journey_routes_after_delete()` preserve cascading `JOURNEY_ROUTE` tombstones via transaction-local GUC `evora.dj_<uuid>`.
   - `evora.sync_is_deleting_account(uuid)` / `evora.sync_user_profiles_before_delete()` suppress orphaned sync log writes during `DELETE /api/v1/me` cascades.

---

## 2. Pre-Migration Checks (Mandatory Before Executing V8)

Run these read-only checks against the target database (example uses local compose Postgres `evora-postgres-dev`):

```powershell
# 1. Verify active Flyway history stops at V7
docker exec evora-postgres-dev psql -U evora_app -d evora_dev -c `
  "SELECT installed_rank, version, description, success, installed_on FROM evora.flyway_schema_history ORDER BY installed_rank;"

# 2. Verify no active locks or long-running transactions on evora schema tables
docker exec evora-postgres-dev psql -U evora_app -d evora_dev -c `
  "SELECT pid, state, wait_event_type, wait_event, query_start, left(query, 80) AS query FROM pg_stat_activity WHERE datname = 'evora_dev' AND state <> 'idle';"

# 3. Verify V8 migration file integrity
Get-FileHash 'backend/src/main/resources/db/migration/V8__offline_sync_cursor_and_idempotency.sql' -Algorithm SHA256
# Expected: A5A3F0A1E2FA04039251C1B105BEB6439CDA0B30DAC382201E4F6E89FFE61302

# 4. Record pre-migration table counts
docker exec evora-postgres-dev psql -U evora_app -d evora_dev -c `
  "SELECT 'user_profiles' AS tbl, count(*) FROM evora.user_profiles
   UNION ALL SELECT 'vehicles', count(*) FROM evora.vehicles
   UNION ALL SELECT 'journeys', count(*) FROM evora.journeys
   UNION ALL SELECT 'journey_routes', count(*) FROM evora.journey_routes
   UNION ALL SELECT 'charging_sessions', count(*) FROM evora.charging_sessions
   UNION ALL SELECT 'battery_consumption_records', count(*) FROM evora.battery_consumption_records;"
```

---

## 3. Pre-Migration Backup & SHA-256 Verification

Take a full PostgreSQL custom-format dump (`-Fc`) before applying V8 and verify both its hash and readability with `pg_restore --list`:

```powershell
$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$backupDir = Join-Path $HOME 'evora-backups'
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
$dumpFile = Join-Path $backupDir "evora_dev_pre_v8_$stamp.dump"

docker exec evora-postgres-dev pg_dump -U evora_app -d evora_dev -Fc > $dumpFile
if ($LASTEXITCODE -ne 0) { throw "pg_dump failed" }

$hash = (Get-FileHash $dumpFile -Algorithm SHA256).Hash
Set-Content -Path "$dumpFile.sha256" -Value "$hash  $(Split-Path $dumpFile -Leaf)"

# Verify archive index integrity
docker exec -i evora-postgres-dev pg_restore --list < $dumpFile | Select-Object -First 25
```

Stop any running API server instances connected to `evora_dev` before running V8 so `ALTER TABLE` schema locks acquire instantaneously without waiting on active requests.

---

## 4. Controlled V8 Application (Authorized Window Only)

Once authorized by the owner, run Flyway either via Spring Boot startup (`dev` profile) or Maven Flyway CLI, strictly on the backed-up database:

```powershell
Set-Location backend
.\mvnw.cmd -B -DskipTests spring-boot:run "-Dspring-boot.run.profiles=dev"
```

*(Terminate the process once health endpoint reports `UP` or use explicit Flyway CLI against target DB.)*

---

## 5. Post-Migration Verification Queries

```sql
-- 1. Confirm V8 succeeded cleanly
SELECT installed_rank, version, description, checksum, success, installed_on
FROM evora.flyway_schema_history
ORDER BY installed_rank;

-- 2. Confirm new tables and columns exist
SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'evora'
  AND table_name IN ('user_sync_state', 'sync_change_log');

-- 3. Confirm all 19 sync triggers are attached across the 6 user-owned tables
SELECT event_object_table, trigger_name, action_timing, event_manipulation
FROM information_schema.triggers
WHERE trigger_schema = 'evora'
  AND trigger_name LIKE 'tr_%sync%' OR trigger_name LIKE 'tr_%mark_account_delete'
ORDER BY event_object_table, trigger_name;

-- 4. Confirm backfill parity: every user profile has a matching user_sync_state row
SELECT count(*) AS profiles_without_sync_state
FROM evora.user_profiles p
LEFT JOIN evora.user_sync_state s ON s.user_id = p.id
WHERE s.user_id IS NULL;
-- Expected: 0
```

---

## 6. Rollback & Restore Strategy

Because V8 adds `NOT NULL` columns, PL/pgSQL functions, triggers, and backfilled `sync_change_log` entries, **do not attempt ad-hoc manual `DROP` DDL in production**. Always roll back by restoring the verified pre-V8 dump (`pg_restore`) after stopping API processes:

```powershell
# 1. Verify dump SHA-256 matches recorded .sha256 file before restoring
Get-FileHash $dumpFile -Algorithm SHA256
Get-Content "$dumpFile.sha256"

# 2. Drop and recreate clean database, then restore pre-V8 snapshot
docker exec evora-postgres-dev psql -U evora_app -d postgres -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = 'evora_dev' AND pid <> pg_backend_pid();"
docker exec evora-postgres-dev dropdb -U evora_app evora_dev
docker exec evora-postgres-dev createdb -U evora_app evora_dev
docker exec -i evora-postgres-dev pg_restore -U evora_app -d evora_dev --no-owner --single-transaction < $dumpFile

# 3. Verify Flyway history is back at V7
docker exec evora-postgres-dev psql -U evora_app -d evora_dev -c "SELECT version, description FROM evora.flyway_schema_history ORDER BY installed_rank;"
```

Also restart previous V7-compatible backend binary if rolling back an environment after a failed rollout.
