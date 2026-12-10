# EVORA Phase 5: Database Migration Report

| | |
|---|---|
| Prepared by | Karteya (backend) |
| Reviewer and approver | Krishna |
| Baseline | Flyway **V8** (`V8__offline_sync_cursor_and_idempotency.sql`), Phase 4 closure |
| Report date | 2026-12-09 |
| Evidence folder | `C:\EVORA_EVIDENCE\phase5_20261209\` |

## 1. Summary

| Item | Status |
|---|---|
| Migrations **applied** during Phase 5 (any database other than throwaway test containers) | **None.** Every database is still at V8 |
| Migrations needed for M1–M5 | **None.** See §2 |
| Migration **proposed** for M6 | **V9: reminders and notification preferences. AWAITING REVIEW AND AUTHORIZATION** |
| Where the proposal lives | `docs/phase5/migrations/V9__reminders_and_notification_preferences.PROPOSED.sql`, deliberately **outside** `backend/src/main/resources/db/migration`, so Flyway cannot pick it up on any machine |
| Tested on | a disposable PostgreSQL 17.11 container only (random name, localhost-only port, removed afterwards): **32/32 checks PASS** (log `70_`) |
| Destructive changes | none |

## 2. Why M1–M5 needed no migration

| Milestone | New behaviour | Served by the existing schema |
|---|---|---|
| M1 Vehicles | `?status=` filter; archive and default rules | index `idx_vehicles_user_status (user_id, vehicle_status) WHERE deleted_at IS NULL` (V2); rules in the service |
| M2 Battery insights | read-only aggregates and history | V5 table `battery_consumption_records`; index `idx_battery_consumption_vehicle_recorded (vehicle_id, recorded_at DESC)` |
| M3 Journey estimates | stateless calculation | reads specs, vehicles and the V5 readings; stores nothing |
| M4 Nearby stations | radius search | index `idx_charging_stations_geo (latitude, longitude)` (V3) as the box pre-filter |
| M5 Session rules and summary | one active session per vehicle; SoC rule; totals | rules in the service under the existing per-user sync lock (`user_sync_state`, V8); aggregates over V4 `charging_sessions` |

A database-level guarantee for the "one active session per vehicle" rule would be a partial unique index `(vehicle_id) WHERE session_status = 'IN_PROGRESS' AND deleted_at IS NULL`. It is **not** proposed now, because the service check is serialised by the per-user lock. It can be added in a later reviewed migration if Krishna prefers (contract §6.5).

## 3. V9 proposal

### 3.1 Contents

| Change | Kind | Effect on existing data |
|---|---|---|
| `user_profiles` + `reminders_enabled boolean NOT NULL DEFAULT true`, `low_battery_alert_pct numeric(5,2)`, `quiet_hours_start time`, `quiet_hours_end time`, and 2 CHECK constraints | add columns | existing rows get `true` / `NULL`; nothing is rewritten (constant default, metadata-only in PostgreSQL 11+) |
| new table `reminders`, with composite foreign keys to `vehicles(user_id, id)` and `journeys(user_id, id)`, 7 CHECK constraints and 3 partial indexes | new table | none |
| `sync_change_log.ck_sync_change_log_entity_type` widened to add `'REMINDER'` | constraint replaced by a strictly wider one | none; all existing rows still satisfy it, which the re-validation confirms |
| 3 triggers on `reminders` reusing the V8 functions `sync_owned_before_write`, `sync_soft_deletable_after_write('REMINDER')`, `sync_owned_after_delete('REMINDER')` | new triggers | none; no V8 function is changed |

Account deletion stays correct with no code change: `reminders.user_id` cascades from `user_profiles`. The V8 account-deletion guard (`evora.deleting_account_id`) suppresses feed writes during the cascade.

### 3.2 Locking and runtime

- **Locks:** `ALTER TABLE user_profiles` and `ALTER TABLE sync_change_log` take brief `ACCESS EXCLUSIVE` locks.
- **Row scans:**
  - The two new `user_profiles` CHECKs scan the profiles, which is trivial at current size.
  - Re-adding the `sync_change_log` CHECK scans the feed once. At current sizes this is milliseconds.
  - For a much larger feed, the same change could be written as `ADD CONSTRAINT … NOT VALID` followed by `VALIDATE CONSTRAINT`. This is not needed now.
- **Transaction:** Flyway runs the whole file in one transaction. PostgreSQL DDL is transactional, so a failure leaves V8 intact.

### 3.3 Test on a disposable database (log `70_`)

Script: `docs/phase5/migrations/Test-V9-OnDisposableDb.ps1`. Krishna can re-run it in Windows PowerShell 5.1 with Docker.

The script:
1. starts `postgres:17-alpine` with a random name on `127.0.0.1`, with a throwaway password, removed at the end;
2. applies **V1–V8 from the repository in order**, exactly as Flyway would;
3. **seeds pre-V9 data** through the V8 triggers (2 users, 2 vehicles, 1 journey);
4. applies the V9 proposal;
5. runs the checks below and removes the container.

| Area | Checks (all PASS) |
|---|---|
| Baseline | the container is ready; V1–V8 each apply cleanly (8 checks); seeding through the V8 triggers works |
| Application | V9 applies on the populated V8 database |
| Additive only | existing feed rows unchanged; existing profiles unchanged (id, version, `change_seq` hash); new preference columns default to `true` / `null` / `null`; no rows deleted |
| Sync feed | a reminder insert appears as `UPSERT` at the user's next `change_seq`; a soft delete appears as a `DELETE` tombstone; the user's feed stays gap-free from 1 |
| Constraints | unknown type, `COMPLETED` without `completed_at`, a journey link on a non-departure type, **another user's vehicle (composite FK)**, a blank title, a repeat > 366, a low-battery threshold outside 5–50, half-set quiet hours and an unknown feed entity type are all rejected; a valid weekly `JOURNEY_DEPARTURE` reminder is accepted |
| Account deletion | deleting the profile removes the user's reminders and feed rows; the other user's data is untouched |
| Clean-up | the disposable container is removed |

**Result: 32 checks, 0 failures, exit 0.**

The first attempt (same log number, overwritten) aborted before any check ran. Its readiness probe hit the image's temporary initialisation server, and PowerShell 5.1 treated psql's stderr as fatal. The script was fixed to wait for `PostgreSQL init process complete` and not to treat stderr as fatal. The container was removed in both runs.

### 3.4 Application plan (only after written approval)

1. Copy the file **unchanged except for its header comment** to `backend/src/main/resources/db/migration/V9__reminders_and_notification_preferences.sql`. Flyway records the checksum on first application, so the header must be final before the first real application.
2. Run `mvnw clean verify`. Testcontainers applies V1–V9 to a disposable database, and the M6 tests run.
3. Re-run the E2E harness. Its throwaway PostgreSQL container is built from V1–V9.
4. **Before `evora_dev`:** take a `pg_dump -Fc` backup and verify that it restores into a scratch database (the Phase 4 V8 procedure).
5. Start the API against `evora_dev`. Flyway applies V9. Then check `flyway_schema_history` (version 9, success) and run the §3.3 assertions read-only.
6. Record the evidence in this report.

### 3.5 Rollback

- **Preferred rollback:** restore the pre-V9 backup from step 4.
- **Reverse script:** one is possible, but it **drops the `reminders` table and the four profile columns, destroying any reminder data**. Under the Phase 5 rules it is therefore destructive and needs Krishna's explicit approval before use. It is not committed as a migration.

### 3.6 Approval request

| Decision | Krishna |
|---|---|
| V9 contents approved as proposed (or list changes) | ☐ |
| Apply V9 to disposable and CI databases (via `db/migration`) | ☐ |
| Apply V9 to `evora_dev` (after backup, §3.4) | ☐ |
| `expo-notifications` approved for local notifications (frontend) | ☐ |

**Until all of these are approved, V9 is not placed under `db/migration`, nothing is applied, and M6 stays BLOCKED (proposal ready).**
