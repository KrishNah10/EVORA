# EVORA — Flyway V8 Database Migration Readiness & Rollback Runbook

- **Target Migration:** `backend/src/main/resources/db/migration/V8__offline_sync_cursor_and_idempotency.sql`
- **SHA-256 Checksum:** `A5A3F0A1E2FA04039251C1B105BEB6439CDA0B30DAC382201E4F6E89FFE61302` (re-verified 2026-12-08 with `Get-FileHash`: MATCH)
- **Current Local `evora_dev` Baseline:** Flyway **V7** (`7 seed tata mahindra battery spec catalog`) — **DO NOT APPLY V8 TO `evora_dev` WITHOUT EXPLICIT OWNER AUTHORIZATION**
- **Target Database Engine:** PostgreSQL 17 (`postgres:17-alpine`, server 17.11), container `evora-postgres-dev`, host port `5432`
- **Local superuser role:** `evora_app` (there is no `postgres` role in this cluster). Commands below run the PostgreSQL 17 client tools **inside** the container over its local socket, so no password is typed, logged or passed on a command line. The host has no PostgreSQL client tools installed.
- **Non-Destructive Status on `evora_dev`:** Verified untouched at V7 prior to Phase 4 acceptance (`0` rows in user tables, `30` seeded rows in `vehicle_battery_specs`, `68` rows in `vehicle_battery_spec_sources`).
- **Revision 2026-12-08 (Krishna's corrections):** binary-safe backup (§3), separate-database restore rehearsal (§3A), corrected trigger verification SQL (§5), local-only destructive rollback restriction (§6). Evidence: `EVORA_PHASE_4_FINAL_V8_VERIFICATION_AND_ACCEPTANCE_EVIDENCE.md`.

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

## 3. Pre-Migration Backup & SHA-256 Verification (binary-safe)

> **Correction (2026-12-08).** The previous version ran `docker exec ... pg_dump -Fc > $dumpFile`. In Windows PowerShell 5.1 the `>` operator re-encodes native-command output as text (UTF-16LE with line-ending translation), which **corrupts a binary custom-format archive**. Its archive check, `docker exec -i ... pg_restore --list < $dumpFile`, does not even parse: `<` is reserved in PowerShell 5.1. **Never pass a `pg_dump` archive through a PowerShell pipeline, `>`, `<`, `Out-File` or `Set-Content`.** The archive must be written by PostgreSQL itself (`--file`) and moved only as a file (`docker cp`).

### 3.1 Verified procedure: client tools inside the `postgres:17-alpine` container (used on 2026-12-08)

```powershell
$Container     = 'evora-postgres-dev'
$DbUser        = 'evora_app'
$SourceDb      = 'evora_dev'
$BackupDir     = 'C:\EVORA_BACKUPS'
$BackupFile    = Join-Path $BackupDir 'evora_dev_pre_v8.dump'
$ContainerDump = '/tmp/evora_dev_pre_v8.dump'

New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
if (Test-Path -LiteralPath $BackupFile) { throw "Backup file already exists: $BackupFile - refusing to overwrite" }

# pg_dump writes the archive itself (--file); nothing passes through PowerShell.
docker exec $Container pg_dump "--username=$DbUser" "--dbname=$SourceDb" --format=custom "--file=$ContainerDump"
if ($LASTEXITCODE -ne 0) { throw "pg_dump failed" }
$inContainerHash = ((docker exec $Container sha256sum $ContainerDump) -split '\s+')[0].ToUpperInvariant()

# Byte-for-byte copy to the host.
docker cp "${Container}:$ContainerDump" "$BackupFile"
if ($LASTEXITCODE -ne 0) { throw "docker cp failed" }

$hostHash = (Get-FileHash -LiteralPath $BackupFile -Algorithm SHA256).Hash
if ($hostHash -ne $inContainerHash) { throw "Host and container SHA-256 differ - copy not byte-identical" }
(Get-Item -LiteralPath $BackupFile).Length            # record the size in bytes
Set-Content -LiteralPath "$BackupFile.sha256" -Value "$hostHash  evora_dev_pre_v8.dump" -Encoding ascii
```

### 3.2 Equivalent procedure if PostgreSQL 17 client tools are installed on the host (not used here)

```powershell
$BackupFile = "C:\EVORA_BACKUPS\evora_dev_pre_v8.dump"
# Supply the password interactively via a pgpass file or PGPASSWORD set from Read-Host -AsSecureString;
# never put it on the command line or in logs.
pg_dump.exe `
  --host=localhost `
  --port=5432 `
  --username=evora_app `
  --format=custom `
  --file="$BackupFile" `
  --dbname=evora_dev
if ($LASTEXITCODE -ne 0) { throw "pg_dump failed" }
```

### 3.3 Archive verification

Copy the **host** artifact back into the container, so the file that will be relied on is the one checked. Then list it. The listing is text, so `Out-File` is safe here:

```powershell
$RestoreInput = '/tmp/evora_v8_restore_input.dump'
docker cp "$BackupFile" "${Container}:$RestoreInput"
if ($LASTEXITCODE -ne 0) { throw "docker cp into container failed" }
$inHash = ((docker exec $Container sha256sum $RestoreInput) -split '\s+')[0].ToUpperInvariant()
if ($inHash -ne (Get-FileHash -LiteralPath $BackupFile -Algorithm SHA256).Hash) { throw "Restore input differs from host backup" }

docker exec $Container pg_restore --list $RestoreInput |
    Out-File "C:\EVORA_BACKUPS\evora_dev_pre_v8_contents.txt" -Encoding utf8
if ($LASTEXITCODE -ne 0) { throw "Backup archive verification failed" }
```

A successful `pg_restore --list` proves only that the archive is readable. **It is not proof that the backup restores.** Restoration is proven only by §3A.

Stop any running API server instances connected to `evora_dev` before running V8 so `ALTER TABLE` schema locks acquire instantaneously without waiting on active requests.

---

## 3A. Restore Rehearsal into a Separate Disposable Database (mandatory before V8)

Restore the verified backup into a **new, uniquely named** database, `evora_v8_restore_test`. **Never restore over, drop, rename or modify `evora_dev`.**

```powershell
$RestoreDb = 'evora_v8_restore_test'
if ($RestoreDb -eq 'evora_dev') { throw "Restore target must never be the source database" }

# The target must not already exist: never overwrite a database that may hold data.
$exists = docker exec $Container psql -U $DbUser -d postgres -X -tA -c "SELECT count(*) FROM pg_database WHERE datname = '$RestoreDb';"
if ([int]$exists -ne 0) { throw "$RestoreDb already exists - inspect it; do not overwrite" }

docker exec $Container createdb "--username=$DbUser" --encoding=UTF8 --template=template0 $RestoreDb
if ($LASTEXITCODE -ne 0) { throw "createdb failed" }

# --exit-on-error + --single-transaction: any error aborts and rolls back the whole restore.
# --no-owner: objects are owned by the restoring role. The only extension is plpgsql (built in).
docker exec $Container pg_restore "--username=$DbUser" "--dbname=$RestoreDb" --exit-on-error --single-transaction --no-owner $RestoreInput
if ($LASTEXITCODE -ne 0) { throw "Restore to separate test database failed" }
```

Then verify the restored database against the source with the same read-only fingerprint query on both. The query covers Flyway history, exact per-table row counts, and catalogue counts and name lists of indexes, constraints, triggers and functions. Also compare data-only and schema-only dump hashes. Two expected, harmless differences:

- `pg_dump` 17.11 emits a random `\restrict <key>` / `\unrestrict <key>` line pair per run. Strip it before hashing.
- `CHECK (col IN (...))` constraints on `varchar` columns deparse with the `::text` cast moved from the whole array to each element after a dump/restore round trip. The constraint name, column and allowed values are identical. Confirm this line by line; do not accept any other schema difference.

Leave `evora_v8_restore_test` in place for review. It is a V7 copy. **Do not apply V8 to it.** Remove it only with separate approval.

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
--    Corrected 2026-12-08: run Queries A, B and C in §5.1 below.

-- 4. Confirm backfill parity: every user profile has a matching user_sync_state row
SELECT count(*) AS profiles_without_sync_state
FROM evora.user_profiles p
LEFT JOIN evora.user_sync_state s ON s.user_id = p.id
WHERE s.user_id IS NULL;
-- Expected: 0
```

### 5.1 Corrected trigger verification SQL

> **Correction (2026-12-08).** The previous query had three defects:
> 1. **Operator precedence.** `trigger_schema = 'evora' AND name LIKE 'a' OR name LIKE 'b'` evaluates as `(schema AND a) OR b`, so the `mark_account_delete` condition was not restricted to the `evora` schema.
> 2. **Wrong row grain.** `information_schema.triggers` returns one row per event. The 12 `INSERT OR UPDATE` triggers appear twice, so it showed 31 rows for 19 triggers.
> 3. **Unescaped wildcard.** `_` in `LIKE 'tr_%...'` is a single-character wildcard.
>
> The corrected SQL uses `pg_trigger` (one row per trigger) and the **exact 19 names** from V8 §5. The table restriction is the 6 user-owned tables in schema **`evora`** (not `public`). V8 attaches **no** triggers to `evora.user_sync_state` or `evora.sync_change_log`, so they are deliberately not listed. The names were machine-checked against V8's `CREATE TRIGGER` statements: 19 of 19 match.

```sql
-- Query A: V8 sync triggers present (expected: 19 rows after V8; 0 rows at V7)
SELECT
    n.nspname                AS schema_name,
    c.relname                AS table_name,
    t.tgname                 AS trigger_name,
    t.tgenabled              AS enabled,
    pg_get_triggerdef(t.oid) AS trigger_definition
FROM pg_trigger t
JOIN pg_class c
    ON c.oid = t.tgrelid
JOIN pg_namespace n
    ON n.oid = c.relnamespace
WHERE n.nspname = 'evora'
  AND c.relname IN (
      'user_profiles',
      'vehicles',
      'journeys',
      'journey_routes',
      'charging_sessions',
      'battery_consumption_records'
  )
  AND (
      t.tgname IN (
          'tr_user_profiles_sync_before_write',
          'tr_user_profiles_sync_after_write',
          'tr_user_profiles_mark_account_delete',
          'tr_vehicles_sync_before_write',
          'tr_vehicles_sync_after_write',
          'tr_vehicles_sync_after_delete',
          'tr_journeys_sync_before_write',
          'tr_journeys_sync_after_write',
          'tr_journeys_sync_before_delete',
          'tr_journeys_sync_after_delete',
          'tr_journey_routes_sync_before_write',
          'tr_journey_routes_sync_after_write',
          'tr_journey_routes_sync_after_delete',
          'tr_charging_sessions_sync_before_write',
          'tr_charging_sessions_sync_after_write',
          'tr_charging_sessions_sync_after_delete',
          'tr_battery_records_sync_before_write',
          'tr_battery_records_sync_after_write',
          'tr_battery_records_sync_after_delete'
      )
  )
  AND NOT t.tgisinternal
ORDER BY c.relname, t.tgname;

-- Query B: expected V8 triggers that are MISSING, disabled or on the wrong table
-- (expected: 0 rows after V8; 19 rows at V7)
WITH expected(table_name, trigger_name) AS (
    VALUES
        ('user_profiles',               'tr_user_profiles_sync_before_write'),
        ('user_profiles',               'tr_user_profiles_sync_after_write'),
        ('user_profiles',               'tr_user_profiles_mark_account_delete'),
        ('vehicles',                    'tr_vehicles_sync_before_write'),
        ('vehicles',                    'tr_vehicles_sync_after_write'),
        ('vehicles',                    'tr_vehicles_sync_after_delete'),
        ('journeys',                    'tr_journeys_sync_before_write'),
        ('journeys',                    'tr_journeys_sync_after_write'),
        ('journeys',                    'tr_journeys_sync_before_delete'),
        ('journeys',                    'tr_journeys_sync_after_delete'),
        ('journey_routes',              'tr_journey_routes_sync_before_write'),
        ('journey_routes',              'tr_journey_routes_sync_after_write'),
        ('journey_routes',              'tr_journey_routes_sync_after_delete'),
        ('charging_sessions',           'tr_charging_sessions_sync_before_write'),
        ('charging_sessions',           'tr_charging_sessions_sync_after_write'),
        ('charging_sessions',           'tr_charging_sessions_sync_after_delete'),
        ('battery_consumption_records', 'tr_battery_records_sync_before_write'),
        ('battery_consumption_records', 'tr_battery_records_sync_after_write'),
        ('battery_consumption_records', 'tr_battery_records_sync_after_delete')
)
SELECT e.table_name, e.trigger_name
FROM expected e
WHERE NOT EXISTS (
    SELECT 1
    FROM pg_trigger t
    JOIN pg_class c ON c.oid = t.tgrelid
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = 'evora'
      AND c.relname = e.table_name
      AND t.tgname = e.trigger_name
      AND NOT t.tgisinternal
      AND t.tgenabled <> 'D'
)
ORDER BY e.table_name, e.trigger_name;

-- Query C: summary (expected after V8: present = 19, disabled = 0; at V7: 0, 0)
SELECT count(*)                                  AS v8_sync_triggers_present,
       count(*) FILTER (WHERE t.tgenabled = 'D') AS v8_sync_triggers_disabled
FROM pg_trigger t
JOIN pg_class c ON c.oid = t.tgrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'evora'
  AND NOT t.tgisinternal
  AND (
      t.tgname LIKE 'tr\_%\_sync\_%' ESCAPE '\'
      OR t.tgname = 'tr_user_profiles_mark_account_delete'
  );
```

**Which checks need V8 applied.** Verified on 2026-12-08 against the restored **V7** copy (`evora_v8_restore_test`): Query A returned 0 rows, Query B returned all 19 names, and Query C returned 0/0. That is the correct V7 baseline, and it proves the SQL runs and resolves the right schema and tables. The post-migration assertions are A = 19 rows, B = 0 rows and C = 19/0. Their companion checks are §5 items 1, 2 and 4, plus the trigger *behaviour* (change-log rows on insert, update and delete; tombstones; account-delete suppression). These can pass **only after V8 is applied**.

Before V8 touches `evora_dev`, run them in a **disposable migration-test database**. Create a fresh database (for example `evora_v8_migration_test`) from the verified backup using the §3A procedure. Do not use `evora_v8_restore_test`, which is preserved as the V7 restore evidence. Applying V8 there is itself a migration and **requires separate explicit authorization**. The backend Testcontainers suite already applies V1–V8 to throwaway `postgres:17-alpine` containers on every `mvnw verify`.

---

## 6. Rollback & Restore Strategy

> **Destructive rollback is permitted only for the specifically identified local `evora_dev` database, and only after Krishna provides separate explicit authorization. It must never be executed against production, staging, shared databases, or the disposable restore-test database.**

Because V8 adds `NOT NULL` columns, PL/pgSQL functions, triggers and backfilled `sync_change_log` entries, **do not attempt ad-hoc manual `DROP` DDL**. Roll back only by restoring the verified pre-V8 backup.

### 6.1 Mandatory preconditions, all recorded before any destructive command

1. **Exact database name**: the target is exactly `evora_dev`, checked with `SELECT current_database();`.
2. **Host and port**: the container is `evora-postgres-dev` (`docker ps` shows `0.0.0.0:5432->5432/tcp`), the local developer machine, not a remote, shared, staging or production host.
3. **Current Flyway version**: recorded from `evora.flyway_schema_history`, which is why rollback is needed (normally `8`).
4. **Verified pre-migration backup** exists (`C:\EVORA_BACKUPS\evora_dev_pre_v8.dump`) and has passed the §3A restore rehearsal.
5. **Backup SHA-256** recomputed now and equal to the recorded `.sha256` value.
6. **Explicit authorization** from Krishna for this specific rollback, with its date and reference recorded.
7. **A documented restore plan**: this section, the stop/restart of API processes, and the post-restore checks in step 3.

### 6.2 Procedure — DO NOT EXECUTE without the separate explicit authorization in 6.1(6)

```powershell
$Container  = 'evora-postgres-dev'
$DbUser     = 'evora_app'
$TargetDb   = 'evora_dev'                                   # the ONLY permitted target
$BackupFile = 'C:\EVORA_BACKUPS\evora_dev_pre_v8.dump'
$AuthorizationRef = ''                                      # fill in: Krishna's explicit approval reference

# Guards: abort unless every precondition holds.
if ($TargetDb -ne 'evora_dev') { throw "Rollback is permitted only for evora_dev" }
if ([string]::IsNullOrWhiteSpace($AuthorizationRef)) { throw "No explicit authorization recorded - stop" }
$ports = docker ps --filter "name=^$Container$" --format '{{.Ports}}'
if ($ports -notmatch '5432->5432') { throw "Unexpected container/port: $ports" }
$db = docker exec $Container psql -U $DbUser -d $TargetDb -X -tA -c "SELECT current_database();"
if ($db -ne 'evora_dev') { throw "Connected database is '$db', not evora_dev" }
docker exec $Container psql -U $DbUser -d $TargetDb -X -c "SELECT installed_rank, version, description, success FROM evora.flyway_schema_history ORDER BY installed_rank;"
$expected = ((Get-Content -LiteralPath "$BackupFile.sha256") -split '\s+')[0]
$actual   = (Get-FileHash -LiteralPath $BackupFile -Algorithm SHA256).Hash
if ($actual -ne $expected) { throw "Backup SHA-256 mismatch - do not restore" }

# 1. Stop every API process connected to evora_dev, then move the verified archive into the container
#    (byte copy; never '<' or a pipeline).
docker cp "$BackupFile" "${Container}:/tmp/evora_dev_rollback.dump"
if ($LASTEXITCODE -ne 0) { throw "docker cp failed" }

# 2. DESTRUCTIVE: drop and recreate evora_dev, then restore the pre-V8 snapshot.
docker exec $Container psql -U $DbUser -d postgres -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = 'evora_dev' AND pid <> pg_backend_pid();"
docker exec $Container dropdb "--username=$DbUser" evora_dev
if ($LASTEXITCODE -ne 0) { throw "dropdb failed" }
docker exec $Container createdb "--username=$DbUser" --encoding=UTF8 --template=template0 evora_dev
if ($LASTEXITCODE -ne 0) { throw "createdb failed" }
docker exec $Container pg_restore "--username=$DbUser" --dbname=evora_dev --exit-on-error --single-transaction --no-owner /tmp/evora_dev_rollback.dump
if ($LASTEXITCODE -ne 0) { throw "pg_restore failed - evora_dev is now EMPTY; re-run the restore from the verified backup" }

# 3. Verify Flyway history is back at V7, and row counts match the pre-V8 record (§2 step 4 / §3A fingerprint).
docker exec $Container psql -U $DbUser -d evora_dev -X -c "SELECT version, description, success FROM evora.flyway_schema_history ORDER BY installed_rank;"
```

Also restart the previous V7-compatible backend binary if rolling back an environment after a failed rollout.
