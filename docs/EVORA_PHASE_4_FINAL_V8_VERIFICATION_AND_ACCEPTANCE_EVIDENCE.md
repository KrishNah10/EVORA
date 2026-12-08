# EVORA — Phase 4 Final V8 Verification and Acceptance Evidence

- **For:** Krishna (owner) — **Prepared by:** Karteya — **Date:** 8 December 2026 (IST)
- **Mode:** verification and documentation only. **No V8 migration, merge, rebase, cherry-pick, push, commit or Git reference change was performed.**
- **Point-in-time record (8 Dec 2026, before V8 was applied).** Superseded for current state by `EVORA_PHASE_4_FINAL_CLOSURE_AND_PHASE_5_HANDOVER.md`: V8 was later applied to local `evora_dev` under Krishna's execution authorization. Local paths are shown as `<projects>` (the folder holding the `EVORA*` worktrees) and `%USERPROFILE%`.
- **Raw evidence directory:** `C:\EVORA_EVIDENCE\phase4_v8_final_20261208\` (paths below are relative to it unless absolute)
- **Backup directory:** `C:\EVORA_BACKUPS\`

## Status summary

| # | Item | Status |
|---|------|--------|
| 1 | V8 runbook corrected (backup, restore rehearsal, trigger SQL, rollback restriction) | VERIFIED COMPLETE (uncommitted edit; awaiting your review) |
| 2 | Binary-safe backup of `evora_dev` | VERIFIED COMPLETE |
| 3 | Archive verification (`pg_restore --list`) | VERIFIED COMPLETE |
| 4 | Restore to separate DB `evora_v8_restore_test` + post-restore checks | VERIFIED COMPLETE |
| 5 | V8 migration SHA-256 | VERIFIED COMPLETE — MATCH |
| 6 | Corrected trigger SQL, run against restored V7 | VERIFIED COMPLETE (V7 baseline); post-V8 assertions NOT STARTED (require V8 in a disposable DB — not authorized) |
| 7 | Backend `mvnw -B clean verify` | VERIFIED COMPLETE — 174 tests, 0 failures, 0 errors, 0 skipped |
| 8 | Frontend typecheck / lint / expo-doctor / jest | VERIFIED COMPLETE — 0 errors / 0 warnings / 20/20 / 6 suites, 24 tests |
| 9 | Git evidence for 3 worktrees | VERIFIED COMPLETE — all branches/HEADs match |
| 10 | `evora_dev` unchanged | VERIFIED COMPLETE |

## Environment facts that changed how the requested commands were applied

- PostgreSQL runs in Docker container `evora-postgres-dev` (`postgres:17-alpine`, server **17.11**, `0.0.0.0:5432->5432/tcp`, volume `evora_postgres_data`), started from `EVORA\backend\compose.yaml`.
- **The host has no PostgreSQL client tools** (`pg_dump.exe`, `pg_restore.exe` and `psql` are not on PATH, and there is no `C:\Program Files\PostgreSQL`). Installing them would be a dependency install, which is outside this task. So the **container's own PostgreSQL 17.11 client tools** were used through `docker exec`. The binary-safety requirement holds: the archive is written by `pg_dump --file` and moved only with `docker cp` (a byte copy). Matching SHA-256 values on both sides prove the copy is exact. The host-tool variant from your brief is kept in the runbook (§3.2) as the equivalent procedure, marked "not used here".
- **The cluster superuser is `evora_app`; there is no `postgres` role** (`01_source_identity.log`). All commands therefore use `--username=evora_app`.
- `docker exec` commands connect over the container's local socket, so **no password was typed, logged or put on a command line**. No `.env` or credential file was read or changed.

---

## 1. Corrected V8 runbook — summary

File: `<projects>\EVORA-backend-phase3\docs\V8_MIGRATION_READINESS.md` (diff: `92_runbook_correction.diff`, +257/−33 lines; **uncommitted**).

| Section | Defect found | Correction |
|---|---|---|
| Header | — | Recorded the environment (container, port, `evora_app` superuser, no host client tools), the checksum re-verification and the revision note. |
| §3 Backup | `docker exec … pg_dump -Fc > $dumpFile`: in PowerShell 5.1, `>` re-encodes native output as text, which **corrupts the binary archive**. | `pg_dump --format=custom --file=…` inside the container, then `docker cp` to `C:\EVORA_BACKUPS\evora_dev_pre_v8.dump`. Refuses to overwrite an existing file. Host and container SHA-256 must match. A `.sha256` sidecar file is written. |
| §3 Archive check | `docker exec -i … pg_restore --list < $dumpFile` **does not parse in PowerShell 5.1** ("The '<' operator is reserved for future use", proven in `91_old_runbook_redirect_parse_check.log`). | The host artifact is copied back into the container and its hash re-checked. Then `pg_restore --list` runs, with `Out-File` used only for the text listing. The runbook states explicitly that a listing is **not** proof of restorability. |
| §3A (new) | No restore rehearsal. | Restore into a new, uniquely named DB `evora_v8_restore_test`: existence pre-check, `createdb`, then `pg_restore --exit-on-error --single-transaction --no-owner`. Followed by a fingerprint and hash comparison and the two documented, expected differences. "Never restore over, drop, rename or modify `evora_dev`." |
| §5 Trigger SQL | (a) `AND … OR …` without parentheses, so `mark_account_delete` escaped the schema filter. (b) `information_schema.triggers` returns one row per event, giving **31 rows for 19 triggers**. (c) Unescaped `_` wildcard. | Queries A, B and C below (§8): `pg_trigger`, schema `evora`, the 6 owning tables, the exact 19 V8 names in a parenthesised group, and `NOT tgisinternal`. Explains which checks need V8 applied in a disposable DB. |
| §6 Rollback | Destructive `dropdb evora_dev` had no gate, plus a binary-unsafe `< $dumpFile` restore. | Your restriction is quoted verbatim, with 7 mandatory preconditions and guard code that `throw`s if the target is not `evora_dev`, the port/container is unexpected, the backup hash mismatches, or no authorization reference is recorded. Restore uses `docker cp`. Marked **DO NOT EXECUTE** without separate authorization. |

All 7 `powershell` blocks in the corrected runbook parse cleanly under Windows PowerShell 5.1.26100 (`90_runbook_ps51_parse_check.log`; parse only, nothing executed).

## 2. Binary-safe backup — actual command and output

Script: `scripts\10_backup.ps1` (the runbook §3.1 procedure). Log: `10_backup.log`.

```text
== pg_dump (custom format, written by pg_dump --file inside container)
docker exec evora-postgres-dev pg_dump --username=evora_app --dbname=evora_dev --format=custom --file=/tmp/evora_dev_pre_v8.dump
pg_dump exit_code=0
SHA-256 inside container: 8E9437B60DEBFF7B2AB1B7485297ED710793B47831B790D901F2922D68D3C70A
== docker cp (byte-for-byte copy to host)
docker cp exit_code=0
Backup file : C:\EVORA_BACKUPS\evora_dev_pre_v8.dump
Size (bytes): 74213
SHA-256 host: 8E9437B60DEBFF7B2AB1B7485297ED710793B47831B790D901F2922D68D3C70A
Host SHA-256 == in-container SHA-256: MATCH
Archive magic header: PGDMP (expected PGDMP)
Wrote C:\EVORA_BACKUPS\evora_dev_pre_v8.dump.sha256
BACKUP_SCRIPT_RESULT=SUCCESS
script_exit_code=0
```

Source identity at backup time (`01_source_identity.log`): `current_database = evora_dev`, `current_user = evora_app`, PostgreSQL 17.11, `evora_dev` oid 16384. Flyway history has 8 rows (schema creation + V1…V7), all `success = t`, latest **V7 "seed tata mahindra battery spec catalog"**.

## 3. Backup file size and SHA-256

| File | Size | SHA-256 |
|---|---|---|
| `C:\EVORA_BACKUPS\evora_dev_pre_v8.dump` | **74,213 bytes** | **`8E9437B60DEBFF7B2AB1B7485297ED710793B47831B790D901F2922D68D3C70A`** |
| `C:\EVORA_BACKUPS\evora_dev_pre_v8.dump.sha256` | 89 bytes | sidecar holding the hash above |
| `C:\EVORA_BACKUPS\evora_dev_pre_v8_contents.txt` | 8,403 bytes | `pg_restore --list` output |

The backup was **not** deleted.

## 4. Backup archive verification — actual output

Script: `scripts\20_verify_and_restore.ps1`. Log: `20_verify_and_restore.log`.

```text
Recorded SHA-256: 8E9437B60DEBFF7B2AB1B7485297ED710793B47831B790D901F2922D68D3C70A
Current  SHA-256: 8E9437B60DEBFF7B2AB1B7485297ED710793B47831B790D901F2922D68D3C70A
SHA-256 of restore input inside container: 8E9437B60DEBFF7B2AB1B7485297ED710793B47831B790D901F2922D68D3C70A
== pg_restore --list
pg_restore --list exit_code=0
TOC entries listed: 106 (written to C:\EVORA_BACKUPS\evora_dev_pre_v8_contents.txt)
  TABLE entries     : 12
  TABLE DATA entries: 12
  INDEX entries     : 24
  CONSTRAINT entries: 37
  FK CONSTRAINT     : 18
  TRIGGER entries   : 2
  FUNCTION entries  : 2
```

These counts are consistent with the live catalogue: 24 stand-alone indexes plus 19 PK/UNIQUE constraint indexes give 43 indexes. The "CONSTRAINT" match of 37 also counts the 18 FK lines, so it is 19 PK/UNIQUE plus 18 FK. CHECK constraints are inline in the table definitions. The restore input was the **host** file copied back into the container, so the artifact proven restorable in §5 is the host backup itself.

## 5. Separate-database restore — actual output

```text
Pre-check: databases named evora_v8_restore_test = 0
== createdb evora_v8_restore_test
createdb exit_code=0
== pg_restore into evora_v8_restore_test
docker exec evora-postgres-dev pg_restore --username=evora_app --dbname=evora_v8_restore_test --exit-on-error --single-transaction --no-owner /tmp/evora_v8_restore_input.dump
pg_restore exit_code=0
RESTORE_SCRIPT_RESULT=SUCCESS
script_exit_code=0
```

- The database did not exist before (pre-check = 0), so no existing data was at risk.
- `--exit-on-error --single-transaction` means any error would have aborted and rolled back the whole restore. Exit code 0 means every TOC entry restored.
- `--no-owner`: objects are owned by `evora_app`, the same role as the source. The only extension is `plpgsql` 1.0 (built in), so no extension handling was needed.

## 6. Restored database verification and source comparison

The same read-only fingerprint query (`fingerprint.sql`) ran on both databases (`02_source_fingerprint_before.log` and `21_restored_fingerprint.log`).

| Check | `evora_dev` (source) | `evora_v8_restore_test` | Result |
|---|---|---|---|
| Connection | OK, exit 0 | OK, exit 0 | ✅ |
| Database oid | 16384 | 32769 | separate databases ✅ |
| Flyway latest / history rows / failed | V7 / 8 / 0 | V7 / 8 / 0 | ✅ identical checksums V1–V7 (`27_…log`) |
| Tables in `evora` | 12 | 12 | ✅ |
| Indexes | 43 | 43 | ✅ name list identical |
| Constraints | 122 | 122 | ✅ name+type list identical |
| Non-internal triggers | 2 (`ck_battery_consumption_route_requires_journey`, `ck_charging_sessions_connector_requires_station`) | same 2 | ✅ |
| Functions | 2 | 2 | ✅ |
| V8 objects (`user_sync_state`, `sync_change_log`, `change_seq`) | absent | absent | ✅ V8 not applied |
| Data-only dump SHA-256 (normalized) | `8d722778…c7e816` | `8d722778…c7e816` | ✅ **byte-identical data** |

Exact row counts, identical in both: `battery_consumption_records 0`, `charging_connectors 0`, `charging_sessions 0`, `charging_stations 0`, `deleted_accounts 0`, `flyway_schema_history 8`, `journey_routes 0`, `journeys 0`, `user_profiles 0`, `vehicle_battery_spec_sources 68`, `vehicle_battery_specs 30`, `vehicles 0`.

`24_diff_source_vs_restored.txt`: the only line that differs in the whole fingerprint is the `database_name` value.

**Independence** (`27_restored_identity_and_independence.log`): distinct `pg_database` entries and oids, `dblink`/`postgres_fdw` extensions = 0, foreign servers = 0.

**Schema-only hash difference, investigated and explained.** The schema-only hashes differ (`06c305fb…` vs `bbab9ea7…`). The full diff (`28_schema_diff_source_vs_restored.diff`, 1,033 lines each) has exactly **23 changed lines**, all `CHECK (col IN (…))` constraints on `varchar` columns. PostgreSQL deparses them with the `::text` cast on the whole array in the source and on each element after the dump/restore round trip. `29_schema_diff_semantic_check.log` confirms programmatically that for all 23, the constraint name, column and complete allowed-value list are identical. No other schema line differs.

**Evidence-handling note.** My first content-hash attempt used a `sed` filter whose shell quoting differed between runs. It also did not strip pg_dump 17.11's random per-run `\restrict <key>` line, so those hashes were not comparable. They are kept unaltered as `SUPERSEDED_*` (see `SUPERSEDED_README.txt`) and are **not** used as evidence. The valid method (`scripts\content_hash.sh`) gave identical results on two consecutive runs before use.

The disposable database `evora_v8_restore_test` is **left in place for your review**. It is at V7, and V8 was not applied to it.

## 7. V8 migration SHA-256 — complete actual output

Log: `40_v8_sha256.log`

```text
PS <projects>\EVORA-backend-phase3> Get-FileHash "backend/src/main/resources/db/migration/V8__offline_sync_cursor_and_idempotency.sql" -Algorithm SHA256 | Format-List

Algorithm : SHA256
Hash      : A5A3F0A1E2FA04039251C1B105BEB6439CDA0B30DAC382201E4F6E89FFE61302
Path      : <projects>\EVORA-backend-phase3\backend\src\main\resources\db\migration\V8__offline_
            sync_cursor_and_idempotency.sql

Expected: A5A3F0A1E2FA04039251C1B105BEB6439CDA0B30DAC382201E4F6E89FFE61302
Actual  : A5A3F0A1E2FA04039251C1B105BEB6439CDA0B30DAC382201E4F6E89FFE61302
Comparison: MATCH
Last commit touching file: c734b548323d66de83507bc5f1df2d3746c1ed72 2026-12-08 02:03:20 +0530 feat(sync): add Flyway V8 per-user change_seq tracking, triggers and concurrency proofs
git status of migration dir (empty = unmodified vs HEAD): []
```

## 8. Corrected trigger verification SQL

The full SQL is in runbook §5.1 and in `v8_trigger_verification.sql`. The trigger names were derived from V8 §5 and machine-checked (`30_trigger_names_check.log`): **19 `CREATE TRIGGER` statements in V8, and Query A and Query B each contain exactly those 19 names (MATCH).**

```sql
-- Query A: expected 19 rows after V8; 0 rows at V7
SELECT n.nspname AS schema_name, c.relname AS table_name, t.tgname AS trigger_name,
       t.tgenabled AS enabled, pg_get_triggerdef(t.oid) AS trigger_definition
FROM pg_trigger t
JOIN pg_class c ON c.oid = t.tgrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'evora'
  AND c.relname IN ('user_profiles', 'vehicles', 'journeys', 'journey_routes',
                    'charging_sessions', 'battery_consumption_records')
  AND (
      t.tgname IN (
          'tr_user_profiles_sync_before_write', 'tr_user_profiles_sync_after_write',
          'tr_user_profiles_mark_account_delete',
          'tr_vehicles_sync_before_write', 'tr_vehicles_sync_after_write', 'tr_vehicles_sync_after_delete',
          'tr_journeys_sync_before_write', 'tr_journeys_sync_after_write',
          'tr_journeys_sync_before_delete', 'tr_journeys_sync_after_delete',
          'tr_journey_routes_sync_before_write', 'tr_journey_routes_sync_after_write',
          'tr_journey_routes_sync_after_delete',
          'tr_charging_sessions_sync_before_write', 'tr_charging_sessions_sync_after_write',
          'tr_charging_sessions_sync_after_delete',
          'tr_battery_records_sync_before_write', 'tr_battery_records_sync_after_write',
          'tr_battery_records_sync_after_delete'
      )
  )
  AND NOT t.tgisinternal
ORDER BY c.relname, t.tgname;
```

Query B (missing, disabled or wrong-table triggers via an expected-list anti-join) and Query C (count and disabled summary) are in the runbook.

**Adaptations from your template, with reasons:** the schema is `evora`, not `public`. `user_sync_state` was dropped from the table list because V8 attaches **no** trigger to it, nor to `sync_change_log`. The other four trigger-bearing tables were added.

**Actual run against the restored V7 database** (`31_trigger_sql_on_restored_v7.log`, exit 0): Query A returned **0 rows**, Query B listed **all 19** names as missing, and Query C returned **0 present / 0 disabled**. This is the correct V7 baseline, and it proves the SQL executes and resolves the right schema and tables.

**Checks that need V8 applied in a disposable migration-test database** (not done; not authorized):
- the post-migration assertions A = 19, B = 0 and C = 19/0;
- runbook §5 items 1, 2 and 4: V8 in Flyway history, the new tables, and backfill parity;
- trigger *behaviour*: change-log rows on insert, update and delete, cascade tombstones, and account-delete suppression.

The runbook says to run these on a fresh database restored from the verified backup (for example `evora_v8_migration_test`), not on `evora_v8_restore_test` and not on `evora_dev`, only after your authorization. Indirect evidence today: the backend Testcontainers suite applies V1–V8 to throwaway `postgres:17-alpine` containers, and its 174 tests pass (§10). That suite includes `SyncSequenceConcurrencyIntegrationTest` and `CatalogAndUpgradeMigrationIntegrationTest`.

## 9. Local-only destructive rollback restriction (runbook §6, verbatim)

> **Destructive rollback is permitted only for the specifically identified local `evora_dev` database, and only after Krishna provides separate explicit authorization. It must never be executed against production, staging, shared databases, or the disposable restore-test database.**

Required before any future destructive operation:
- exact database name;
- host and port;
- current Flyway version;
- verified pre-migration backup;
- backup SHA-256;
- explicit authorization;
- documented restore plan.

The guard code in the runbook enforces these, and **the rollback procedure was not executed.**

## 10. Backend test execution — actual

Log: `60_backend_mvn_clean_verify.log`. XML cross-check: `61_backend_surefire_xml_totals.log`. Reports preserved in `backend_surefire_reports\`.

| Field | Value |
|---|---|
| Worktree / branch / HEAD | `EVORA-backend-phase3\backend` / `feature/phase4-backend` / `0364896fb5383f1ac420ce4ade11e2f8b54d191a` |
| Command | `$env:JAVA_HOME="$env:USERPROFILE\.jdks\jdk-25.0.5.1+2"; $env:Path="$env:JAVA_HOME\bin;$env:Path"; .\mvnw.cmd -B clean verify` |
| Java | `openjdk version "25.0.5.1" 2026-11-17 LTS` (Temurin-25.0.5.1+2) |
| Docker (Testcontainers) | server 29.7.2 |
| Result | **BUILD SUCCESS**, Maven exit code **0**, total time 43.7 s |
| Tests / failures / errors / skipped | **174 / 0 / 0 / 0** (Maven summary; the 27 XML reports independently sum to the same) |
| Surefire report count | **27** `TEST-*.xml` (no failsafe reports; the integration tests run under Surefire) |
| Report location | `<projects>\EVORA-backend-phase3\backend\target\surefire-reports\` (copy in the evidence dir) |

The `WARN … violates foreign key/check constraint` lines in the log come from the negative-path tests in `ReferentialIntegrityIntegrationTest`, which expect those rejections. The tests use a Testcontainers database through `@DynamicPropertySource`, not `evora_dev` (confirmed in §12).

## 11. Frontend test execution — actual

Worktree `EVORA-frontend-phase4\frontend`, branch `feature/phase4-frontend`, HEAD `0949a28ff9a7fe9a76f76d46568fdd4a2c977a5f`. Node **v22.23.5** (`%USERPROFILE%\.nodes\node-v22.23.5-win-x64\node.exe`, satisfying the `>=22 <23` engines range), npm 10.9.9. No dependency or code was changed.

| Command | Exit code | Result | Log |
|---|---|---|---|
| `npm run typecheck` (`tsc --noEmit`) | 0 | **0 errors** (no diagnostics output) | `71_frontend_typecheck.log` |
| `npm run lint` (`expo lint`) | 0 | **0 errors, 0 warnings** (no output) | `72_frontend_lint.log` |
| `npx expo-doctor` | 0 | **20/20 checks passed** | `73_frontend_expo_doctor.log` |
| `npx jest --verbose --watchAll=false` | 0 | **6/6 suites, 24/24 tests passed**, 0 snapshots | `74_frontend_jest.log` |

The captured `--verbose` log contains only the summary; the per-test lines did not appear in the captured stream. For a per-test record, Jest was run once more with `--json --outputFile`: exit 0, again 6/6 suites and 24/24 tests, 0 failed, 0 pending (`75_frontend_jest_json_run.log`, `75_frontend_jest_results.json`). Suites:
- `uiStore` (3);
- `apiSchemasAndClient` (6);
- `feedbackComponents` (4);
- `authManager` (3);
- `sqliteOfflineLayer` (4);
- `syncAndIsolation` (4).

The only stderr noise is Node's `ExperimentalWarning: SQLite is an experimental feature`, from the real `node:sqlite` engine used by the offline-layer tests.

## 12. Expo Doctor output (complete)

```text
PS <projects>\EVORA-frontend-phase4\frontend> npx expo-doctor
Running 20 checks on your project...
20/20 checks passed. No issues detected!
exit_code=0
```

## 12a. `evora_dev` remained unchanged

- The fingerprint before the backup (22:29) and at the end (22:35, after the backup, restore and both test suites) is **identical**: `81_diff_source_before_vs_final.txt`, diff exit 0. That covers Flyway history, all row counts, and every index, constraint, trigger and function.
- The normalized data-only SHA-256 of `evora_dev` is the same at 22:31 and 22:35 (`8d722778…c7e816`). It also equals that of the restored copy taken from the 22:29:59 backup.
- Final state (`82_final_db_state.log`): `evora_dev` is at Flyway **V7**, and `evora_v8_restore_test` is at **V7**.

## 13. Git evidence — all three worktrees

Pre-edit capture: `50_git_evidence_pre_edit.log`. Final capture, after the runbook edit and this report: `93_git_evidence_final.log`. Only read-only commands were used (`branch --show-current`, `rev-parse`, `status --short`, `log -5 --oneline`, `worktree list`, `diff`).

| Worktree | Branch (expected → actual) | HEAD (expected → actual) | Clean before edit | Final status |
|---|---|---|---|---|
| `<projects>\EVORA` | main → **main** ✅ | d67a5e75e1f029bee0c5670d7b07cbef4014a132 → **same** ✅ | yes | clean (no output) |
| `<projects>\EVORA-backend-phase3` | feature/phase4-backend → **same** ✅ | 0364896fb5383f1ac420ce4ade11e2f8b54d191a → **same** ✅ | yes | ` M docs/V8_MIGRATION_READINESS.md` (runbook correction) and `?? docs/EVORA_PHASE_4_FINAL_V8_VERIFICATION_AND_ACCEPTANCE_EVIDENCE.md` (this report); nothing else |
| `<projects>\EVORA-frontend-phase4` | feature/phase4-frontend → **same** ✅ | 0949a28ff9a7fe9a76f76d46568fdd4a2c977a5f → **same** ✅ | yes | clean (no output), unchanged by the test runs |

`git log -5 --oneline`:

```text
EVORA (main)
d67a5e7 Merge pull request #12 from KrishNah10/feature/phase3-completion
644dc6d docs(handover): record PR #12, CI and committed-harness E2E results
10c5cb9 feat(api): battery-spec catalogue, account deletion and Phase 3 hardening
91b8b67 Merge pull request #11 from KrishNah10/chore/phase3-verification
87a4e0e test(api): Phase 3 verification, error-handling tests and handover

EVORA-backend-phase3 (feature/phase4-backend)
0364896 docs(db): add Flyway V8 migration readiness, backup and restore runbook
5e0a347 fix(sync): serialize account deletion with sync state lock and verify cascade/convergence
3e93a4e fix(security): restrict anonymous GET catalog matcher, actuator exposure and OpenAPI metadata
b16761b docs: update roadmap, database design, backend README and Phase 4 handover
b6fcdd5 feat(sync): add waypoint schema v1 validation, reserve SoC warnings and GET /api/v1/sync/changes

EVORA-frontend-phase4 (feature/phase4-frontend)
0949a28 chore(expo): update android/ios run scripts from prebuild
3f23e2b fix(auth,ui): add oauth/callback route and reactive post-sync UI refresh
639f29f feat(sync): implement Stage 6-7 sync engine, conflict resolution, guest draft promotion and interactive screens
0122553 feat(offline): implement Stage 5 versioned expo-sqlite schema, repositories and self-test
f8f34f4 feat(auth): implement Keycloak OIDC PKCE S256 login, secure-store storage and single-flight refresh
```

## 14. Explicit confirmations

- **No Flyway V8 migration was applied** to `evora_dev`, to `evora_v8_restore_test`, or to any other non-test database. Both remain at V7. V8 ran only inside the backend suite's throwaway Testcontainers.
- **No destructive rollback**; nothing was dropped, renamed or restored over `evora_dev`.
- **No merge, rebase, cherry-pick, push, commit, branch, reset, checkout or other Git reference change.**
- No `.env`, credential or production configuration change. Supabase was not touched or reintroduced. No dependency installed or modified.
- Created on this machine: the database `evora_v8_restore_test` (kept for review); `C:\EVORA_BACKUPS\` (backup, sidecar, listing); `C:\EVORA_EVIDENCE\phase4_v8_final_20261208\`; and container scratch files in `evora-postgres-dev:/tmp` (`evora_dev_pre_v8.dump`, `evora_v8_restore_input.dump`, `fingerprint.sql`, `content_hash.sh`, `v8_trigger_verification.sql`).

## Open items awaiting your decision

1. Review the runbook correction. It is an **uncommitted** change to `docs/V8_MIGRATION_READINESS.md` on `feature/phase4-backend`. This report is an untracked file next to it. Committing either needs your authorization.
2. Authorization (or not) to apply V8 in a **disposable migration-test database** to run the post-V8 trigger and backfill assertions. This is a separate step from applying V8 to `evora_dev`.
3. Authorization for the V8 migration of `evora_dev`, and for Git integration of the Phase 4 branches.
4. Whether to keep or drop `evora_v8_restore_test` and the container `/tmp` copies. Cleanup was not performed.
