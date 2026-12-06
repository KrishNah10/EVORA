# EVORA — Phase 2 Database Security & Migration Runbook

This directory consolidates the validated Phase 2 database security scripts, local Docker Auth compatibility scripts, and operational procedures for EVORA (`PostgreSQL 17`). The Flyway post-migration hardening callback lives with the migrations it protects: [`src/main/resources/db/migration/afterMigrate.sql`](../../../src/main/resources/db/migration/afterMigrate.sql).

> **Status (2026-12-06):** Every script here has been executed end to end on disposable containers: vanilla `postgres:17-alpine` and the Supabase image `supabase/postgres:17.12.0.005`, against the real Flyway `V1`–`V5`. **None has been executed against the live Supabase project `bpikdjmpzifmdlhqyjai`**; that requires explicit project-owner approval (see section 2).

> **Governance Rule:** Never execute cloud scripts against Supabase without explicit project-owner approval. Never commit `.env` files, passwords, or access tokens.

---

## 1. Consolidated Script Inventory & Required Roles

| File | Environment | Executing Role | Purpose |
|---|---|---|---|
| [cloud/step3_provision.sql](./cloud/step3_provision.sql) | Supabase Cloud | `postgres` (non-superuser) | Creates `evora_migrator` (expired login window, `CONNECTION LIMIT 3`) and `evora_app_runtime` (`CONNECTION LIMIT 10`), creates private schema `evora` owned by `evora_migrator`, configures `DEFAULT PRIVILEGES`, sets `search_path` and timeouts, and verifies strict pre/post gates in one transaction. |
| [cloud/p001_user_profiles_auth_fk.sql](./cloud/p001_user_profiles_auth_fk.sql) | Supabase Cloud | `postgres` (temporary `INHERIT TRUE, SET FALSE` on `evora_migrator`) | Attaches `fk_user_profiles_auth_user` (`evora.user_profiles.id -> auth.users(id) ON DELETE CASCADE`) after Flyway `V2` without changing table ownership or granting elevated Supabase roles. |
| [cloud/verify_readonly.sql](./cloud/verify_readonly.sql) | Supabase Cloud | `postgres` (`BEGIN READ ONLY`) | Non-destructive catalog audit (`B1`–`B7`, `R1`–`R10`, `S1`–`S10`) returning `PASS`, `FAIL`, or `N/A` at any lifecycle stage. |
| [cloud/rollback_r2_auth_fk.sql](./cloud/rollback_r2_auth_fk.sql) | Supabase Cloud | `postgres` | Drops only `fk_user_profiles_auth_user` (`RESTRICT`), preserving all rows and tables. |
| [cloud/rollback_r1_provisioning.sql](./cloud/rollback_r1_provisioning.sql) | Supabase Cloud | `postgres` | Pre-migration rollback only. Aborts if `evora` contains any object (including `flyway_schema_history`) or unexpected role dependencies; removes `evora` with `DROP SCHEMA ... RESTRICT` and drops both EVORA roles. After `V1`–`V5` it refuses by design (tested: `schema evora contains 12 object(s)`); there is no automated post-migration teardown. |
| [`db/migration/afterMigrate.sql`](../../../src/main/resources/db/migration/afterMigrate.sql) | Cloud & Local (deployed with the application) | `evora_migrator` (via Flyway) | Idempotent post-migration callback revoking all privileges on `evora.flyway_schema_history` from `PUBLIC` and `evora_app_runtime`. |
| [local/init/01-local-auth-stub.sql](./local/init/01-local-auth-stub.sql) | Local Docker only | Local bootstrap superuser (`POSTGRES_USER`) | Creates minimal local `auth.users(id uuid PRIMARY KEY)` stub for FK compatibility. Aborts if Supabase roles (`supabase_admin`, `supabase_auth_admin`) exist. |
| [local/init/02-local-roles.sql](./local/init/02-local-roles.sql) | Local Docker only | Local bootstrap superuser (`POSTGRES_USER`) | Creates `evora_migrator` and `evora_app_runtime`, adopts existing `evora` objects on existing volumes, and configures schema/default ACLs. |
| [local/privileged/p001-local-user-profiles-auth-fk.sql](./local/privileged/p001-local-user-profiles-auth-fk.sql) | Local Docker only | Local bootstrap superuser (`POSTGRES_USER`) | Attaches identical `fk_user_profiles_auth_user` after `V2` in local Docker / Testcontainers environments. *(Must live outside `/docker-entrypoint-initdb.d`.)* |

---

## 2. Cloud Execution Order (After Explicit Owner Approval)

1. **Pre-Provisioning Audit (`postgres`):** Run [cloud/verify_readonly.sql](./cloud/verify_readonly.sql) — confirm `B1`–`B7` are `PASS` and all `R*`/`S*` checks are `N/A`.
2. **Provision Roles & Private Schema (`postgres` via `psql`):** Run [cloud/step3_provision.sql](./cloud/step3_provision.sql) through Session Pooler (`5432`, `?sslmode=require`) and set SCRAM passwords interactively with `\password` (never in SQL text or logs). `evora_migrator` remains locked (`VALID UNTIL '2000-01-01'`) until a migration window opens.
3. **Post-Provisioning Audit (`postgres`):** Re-run [cloud/verify_readonly.sql](./cloud/verify_readonly.sql) — confirm zero `FAIL` rows (`24 PASS`, `3 N/A` for pre-`V1`/`V2` checks `S5`, `S6`, `S8`).
4. **Migration Window (only after migrations `V1`–`V5` are approved):** Follow Section 3 below: run the `migrate` profile job as `evora_migrator.<project-ref>` (applies `V1`–`V5` and `afterMigrate.sql`), run [cloud/p001_user_profiles_auth_fk.sql](./cloud/p001_user_profiles_auth_fk.sql) as `postgres`, close the migration window, and verify zero `FAIL` rows in [cloud/verify_readonly.sql](./cloud/verify_readonly.sql) (rehearsal result: `27 PASS`, `0 FAIL`, `0 N/A`).
5. **Application Runtime (`evora_app_runtime.<project-ref>`):** Start the backend with the `supabase` profile and `SUPABASE_FLYWAY_ENABLED=false`. Hibernate `ddl-auto: validate` checks all nine entity mappings at startup.

---

## 3. Flyway Migration-Window Security Protocol

### Why `V1` Temporarily Needs `CREATE ON DATABASE`
`V1__create_initial_schema.sql` executes `CREATE SCHEMA IF NOT EXISTS evora;`. In PostgreSQL 17, `CREATE SCHEMA IF NOT EXISTS` checks `CREATE` privilege on the target database **before** checking whether the schema already exists. Even when `evora` already exists (created in Step 3), `evora_migrator` fails `V1` with `SQLSTATE 42501: permission denied for database postgres` unless `CREATE ON DATABASE postgres` is temporarily granted during the first migration window (`V1`). Subsequent migrations (`V2`–`V5`) operate exclusively inside schema `evora` and do not need database-level `CREATE`.

### Opening & Closing a Migration Window (`postgres`)

1. **Quiesce Runtime:** Stop running backend instances (`pg_stat_activity` should show `0` sessions for `evora_app_runtime` before `P001`).
2. **Open Window (`postgres`):**
   ```sql
   ALTER ROLE evora_migrator VALID UNTIL '<YYYY-MM-DD HH:MM:SS+00>'; -- e.g. now() + 2 hours
   -- First window (V1) ONLY:
   GRANT CREATE ON DATABASE postgres TO evora_migrator;
   ```
3. **Run the One-Off Migration Job (`migrate` profile, as `evora_migrator.<project-ref>`):**
   - The `migrate` profile ([application-migrate.yml](../../../src/main/resources/application-migrate.yml)) runs **Flyway only** and exits: no web server, no JPA, and no `evora_app_runtime` connection pool, so the `P001` precondition "no runtime sessions" holds. Supply its credentials through environment variables only (never as command-line arguments), from `EVORA\backend`:
     ```powershell
     $env:MIGRATION_DATABASE_URL      = "jdbc:postgresql://<session-pooler-host>:5432/postgres?sslmode=require"
     $env:MIGRATION_DATABASE_USERNAME = "evora_migrator.<project-ref>"
     $env:MIGRATION_DATABASE_PASSWORD = "<entered interactively, never stored in Git>"
     java -jar target\backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=migrate
     Remove-Item Env:MIGRATION_DATABASE_PASSWORD
     ```
   - If the window is still closed, the job fails with `password authentication failed for user "evora_migrator"` (tested), because Supavisor and PostgreSQL reject an expired `VALID UNTIL`.
   - On the first `V2` rollout, immediately run [cloud/p001_user_profiles_auth_fk.sql](./cloud/p001_user_profiles_auth_fk.sql) as `postgres`.
   - Do **not** migrate by starting the `supabase` profile with `SUPABASE_FLYWAY_ENABLED=true`: that starts the runtime pool before `P001` and would run Flyway as the runtime login, which fails closed (no `CREATE`).
4. **Close Window (`postgres` — ALWAYS run, even if Flyway failed):**
   ```sql
   REVOKE CREATE ON DATABASE postgres FROM evora_migrator;
   ALTER ROLE evora_migrator VALID UNTIL '2000-01-01 00:00:00+00';
   ```
5. **Verify State (`postgres`):** Run [cloud/verify_readonly.sql](./cloud/verify_readonly.sql) and confirm:
   - `R7` (`PASS`): `evora_migrator` login window is closed (`rolvaliduntil < now()`).
   - `R8` (`PASS`): Neither `evora_app_runtime` nor `evora_migrator` holds `CREATE ON DATABASE`.
   - `S5` (`PASS`): `evora_app_runtime` holds **zero** privileges on `evora.flyway_schema_history`.
   - `S6` (`PASS`): `evora_app_runtime` holds `SELECT/INSERT/UPDATE/DELETE` only on application tables.

### Failure Recovery (If Flyway Fails Mid-Window)
1. **Immediately close the window first** (`REVOKE CREATE ON DATABASE postgres FROM evora_migrator;` and `ALTER ROLE evora_migrator VALID UNTIL '2000-01-01 00:00:00+00';`) so no elevated privileges or open migrator login persist while diagnosing.
2. Terminate any stray `evora_migrator` sessions (`SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE usename = 'evora_migrator';` if needed).
3. Inspect `evora.flyway_schema_history` as `postgres` (or `evora_migrator` after checking) and note that PostgreSQL transactional DDL rolls back failed statements cleanly; fix the migration defect in a new migration/fix before opening a fresh window.
4. Run [cloud/verify_readonly.sql](./cloud/verify_readonly.sql) to confirm `R7`, `R8`, and `S5` are `PASS` before restarting runtime.

---

## 4. Local Docker Initialization & Existing-Volume Upgrade

Local development supports two modes:

| Mode | When | Flyway runs as | Application runs as | `auth.users` FK |
|---|---|---|---|---|
| **Single-user (default, unchanged)** | Existing volume, nothing done | `evora_app` (superuser) | `evora_app` | not attached (no `auth` stub) |
| **Role-separated (mirrors Supabase)** | Fresh volume, or existing volume after the upgrade below | `evora_migrator` | `evora_app_runtime` | attached by `p001-local` |

Both modes were tested with the real `V1`–`V5`.

- **Fresh volume:** [backend/compose.yaml](../../../compose.yaml) mounts [local/init/](./local/init/) (`01-local-auth-stub.sql`, `02-local-roles.sql`) into `/docker-entrypoint-initdb.d:ro`. PostgreSQL runs them **only** when the data volume is empty. [local/privileged/p001-local-user-profiles-auth-fk.sql](./local/privileged/p001-local-user-profiles-auth-fk.sql) stays **outside** that directory, because `evora.user_profiles` does not exist during bootstrap.
- **Existing volume (`evora_postgres_data`), optional upgrade to role-separated mode.** This is non-destructive and idempotent; it never deletes the volume. Run from `EVORA\backend`:
  ```powershell
  # 1. auth stub + roles (adopts the existing evora schema / Flyway history to evora_migrator)
  Get-Content docs\database\security\local\init\01-local-auth-stub.sql | docker exec -i evora-postgres-dev psql -U evora_app -d evora_dev -v ON_ERROR_STOP=1
  Get-Content docs\database\security\local\init\02-local-roles.sql    | docker exec -i evora-postgres-dev psql -U evora_app -d evora_dev -v ON_ERROR_STOP=1
  # 2. local passwords (interactive; never stored in Git)
  docker exec -it evora-postgres-dev psql -U evora_app -d evora_dev -c "\password evora_migrator"
  docker exec -it evora-postgres-dev psql -U evora_app -d evora_dev -c "\password evora_app_runtime"
  # 3. in backend/.env: DB_USERNAME=evora_app_runtime, DB_PASSWORD=..., DB_FLYWAY_USERNAME=evora_migrator, DB_FLYWAY_PASSWORD=...
  # 4. apply V2-V5 as evora_migrator, then attach the auth FK
  $env:MIGRATION_DATABASE_URL = "jdbc:postgresql://localhost:5432/evora_dev"; $env:MIGRATION_DATABASE_USERNAME = "evora_migrator"; $env:MIGRATION_DATABASE_PASSWORD = "<local migrator password>"
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=migrate"
  Get-Content docs\database\security\local\privileged\p001-local-user-profiles-auth-fk.sql | docker exec -i evora-postgres-dev psql -U evora_app -d evora_dev -v ON_ERROR_STOP=1
  # 5. normal development
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
  ```
  Rehearsed on a restore of a read-only `pg_dump` of the real local database: V2–V5 applied on top of the existing V1 history, all `evora` objects owned by `evora_migrator`, FK attached, runtime denied on `flyway_schema_history`, application `UP`.
- **Rule for role-separated volumes:** always run Flyway as `evora_migrator` (`DB_FLYWAY_USERNAME`, or the `migrate` profile). If `evora_app` (superuser) migrates instead, the new tables are owned by `evora_app` and the schema default privileges do not grant them to `evora_app_runtime`.
- **Local password rotation:** `01` and `02` intentionally omit passwords; set local passwords for `evora_app`, `evora_migrator`, and `evora_app_runtime` separately via `ALTER ROLE` / `\password`.
- **Automated coverage:** the Maven integration tests (`MigrationAndRoleSecurityIntegrationTest`, `ReferentialIntegrityIntegrationTest`, `RepositoryIntegrationTest`, `MigrateProfileIntegrationTest`) boot disposable PostgreSQL 17 containers initialised with these exact `local/init` scripts. They never touch `evora-postgres-dev` or its volume.

---

## 5. Schema Objects Beyond Tables (relevant to audits)

`V4` and `V5` create two plpgsql functions plus constraint triggers, owned by `evora_migrator`:

- `evora.ck_charging_sessions_connector_requires_station()`
- `evora.ck_battery_consumption_route_requires_journey()`

They enforce "connector requires station" and "route requires journey" as `DEFERRABLE INITIALLY DEFERRED` constraint triggers rather than `CHECK` constraints. Deleting a station or journey cascades to its connectors or routes, and PostgreSQL queues the cascaded `SET NULL` after the parent's own `SET NULL`; an immediate `CHECK` aborted those deletes in testing. The route invariant is security-relevant: it prevents a battery reading from referencing another user's route.

`EXECUTE` is revoked from `PUBLIC` by the default privileges (`verify_readonly.sql` S7 = PASS), and `evora_app_runtime` holds no `EXECUTE`. PostgreSQL does not check `EXECUTE` when a trigger fires.
