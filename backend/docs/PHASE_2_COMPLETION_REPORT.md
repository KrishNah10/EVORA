# EVORA — Phase 2 Completion Report

> **Historical record (superseded in Phase 3).** This report describes Phase 2 as delivered for Supabase. EVORA later dropped Supabase in favour of local PostgreSQL 17 and Keycloak. The Supabase profile, role-separation scripts, migration-window runbook and `auth.users` foreign key it mentions have been removed; links to them point to files that no longer exist on `main` (see Git history at `7c4e9a5`). The domain schema (`V1`–`V5`) is unchanged. Current state: [DATABASE_DESIGN.md](DATABASE_DESIGN.md) and the [backend README](../README.md).

- **Date:** 2026-12-06
- **Branch:** `feature/database-security-foundation` (base: `main` @ `5e72406`)
- **Phase 2 scope** ([DEVELOPMENT_ROADMAP.md](../../docs/DEVELOPMENT_ROADMAP.md)): database modelling, Flyway migrations `V2`–`V5`, JPA entities, Spring Data repositories, and integration validation against PostgreSQL 17. This includes the Supabase setup and database security foundation steps.
- **Verdict:** **Implementation complete; production approval pending.** Everything in scope is implemented and verified locally and on the Supabase PostgreSQL image. Nothing has been executed against the live Supabase project `bpikdjmpzifmdlhqyjai`; that requires explicit project-owner approval.

---

## 1. Requirement Matrix

Status key: **PASS** = implemented and verified; **BLOCKED** = needs owner approval or an external action; **N/A** = outside the approved Phase 2 scope (roadmap phase given).

| # | Requirement | Status | Evidence |
|---|---|---|---|
| 1 | 9-entity relational design aligned with Supabase Auth | PASS | [DATABASE_DESIGN.md](./DATABASE_DESIGN.md) §1–§8 |
| 2 | Flyway `V2`–`V5`, forward-only, `V1` unchanged | PASS | `src/main/resources/db/migration/`; applied in order as `evora_migrator` (`MigrationAndRoleSecurityIntegrationTest`) |
| 3 | Migrations identical on local and Supabase (no `auth.*` DDL) | PASS | `V2` has no `auth` reference; FK via P001 (§5.1); rehearsal on `supabase/postgres:17.12.0.005` |
| 4 | `user_profiles.id → auth.users.id ON DELETE CASCADE` | PASS (local and Supabase image) / BLOCKED (live) | P001 and `p001-local`; cascade verified in tests and on the Supabase image |
| 5 | Cross-tenant ownership enforced in PostgreSQL | PASS | Composite FKs; 4 rejection tests in `ReferentialIntegrityIntegrationTest` |
| 6 | Offline-sync columns, soft-delete partial unique indexes | PASS | `sync_version`, `client_updated_at`, `deleted_at`; `uq_vehicles_user_default` test |
| 7 | JPA entities for all 9 tables, `ddl-auto: validate` | PASS | `entity/`; context starts with `validate` locally and against the Supabase image |
| 8 | Spring Data repositories, owner-scoped | PASS | `repository/`; `RepositoryIntegrationTest` |
| 9 | Integration validation against PostgreSQL 17 | PASS | 4 Testcontainers test classes (40 tests) |
| 10 | Least-privilege roles (`evora_migrator`, `evora_app_runtime`) | PASS (scripts tested) / BLOCKED (live) | `docs/database/security/`; runtime privilege matrix tests; `verify_readonly.sql` 27/27 PASS on the Supabase image |
| 11 | Runtime cannot run DDL or reach `auth` / Flyway history | PASS | `MigrationAndRoleSecurityIntegrationTest` (SQLSTATE 42501 assertions) |
| 12 | Flyway as one-off job, runtime quiesced before P001 | PASS | `migrate` profile; `MigrateProfileIntegrationTest`; Supabase-image rehearsal (0 runtime sessions) |
| 13 | `SUPABASE_FLYWAY_ENABLED=false` by default | PASS | `application-supabase.yml` unchanged |
| 14 | Local Docker compatibility (fresh and existing volume) | PASS | `compose.yaml` init mount; existing-volume upgrade rehearsed on a restored read-only dump |
| 15 | Environment variables documented; `.env` never committed | PASS | `.env.example`, [SUPABASE_SETUP.md](./SUPABASE_SETUP.md) §3; `.gitignore` |
| 16 | SSL to Supabase | PASS (configured) | `sslmode=require` in URL and Hikari properties (unchanged, PR #3) |
| 17 | Row Level Security | PASS (documented decision) | RLS deliberately off on `evora` (§2.3); schema private; asserted by test and S9 |
| 18 | Rollback procedures | PASS | R2 and R1 exercised on the Supabase image (R1 correctly refuses after migrations) |
| 19 | Documentation | PASS | This report; runbook; design notes §9; backend README |
| 20 | Live Supabase provisioning and migration | **BLOCKED** | Requires owner approval (§5) |
| 21 | Spring Security JWT / Supabase Auth integration | N/A (Phase 3) | Roadmap Phase 3 |
| 22 | REST APIs, request validation, error model | N/A (Phase 3) | Roadmap Phase 3; existing `server.error` hides messages and stack traces |
| 23 | Frontend–backend integration | N/A (Phase 4) | Frontend makes no API calls yet; typecheck passes |

---

## 2. What Was Built

**Migrations** (`src/main/resources/db/migration/`)
- `V2` — `user_profiles`, `vehicle_battery_specs`, `vehicles`
- `V3` — `charging_stations`, `charging_connectors`
- `V4` — `journeys`, `journey_routes`, `charging_sessions`, plus the deferred connector-requires-station invariant
- `V5` — `battery_consumption_records`, plus the deferred route-requires-journey invariant
- `afterMigrate.sql` — keeps `evora_app_runtime` away from `flyway_schema_history`

**Java** (`com.evora.backend`)
- `entity/`: `BaseEntity` (assigned UUID, `Persistable`, UTC microsecond audit timestamps), `SyncableEntity`, 9 entities, and 18 enums.
- `repository/`: 9 repositories. The five user-owned ones extend `Repository` and expose only owner-scoped reads (route reads join the owning journey), so no unscoped `findById`/`findAll` exists to be misused.

**Configuration**
- `application-migrate.yml`: Flyway-only job, with no runtime pool, JPA or web server.
- `application-dev.yml`: optional `DB_FLYWAY_USERNAME`/`DB_FLYWAY_PASSWORD`. These default to the datasource login, so existing setups behave as before.
- `compose.yaml`: mounts `docs/database/security/local/init` for fresh volumes only.
- `pom.xml`: test-scope Testcontainers (`testcontainers-postgresql`, `testcontainers-junit-jupiter`), version managed by the Spring Boot BOM.

---

## 3. Defects Found by Testing and Fixed

1. **Station and journey deletes failed.** An immediate `CHECK (connector_id IS NULL OR station_id IS NOT NULL)` aborted `DELETE FROM charging_stations`, because PostgreSQL queues the cascaded `SET NULL (connector_id)` after the parent FK's `SET NULL (station_id)`. Journey → route → battery readings behaved the same way. **Fix:** both invariants are now `DEFERRABLE INITIALLY DEFERRED` constraint triggers.
2. **Orphaned connector and route ids.** After fix 1, the composite `MATCH SIMPLE` FK action no longer matched once the parent column was already `NULL`, leaving `connector_id` / `journey_route_id` set. **Fix:** single-column FKs `fk_charging_sessions_connector` and `fk_battery_consumption_route` with `ON DELETE SET NULL`.
3. **Misleading audit detail.** The `verify_readonly.sql` S6 detail column listed `flyway_schema_history` among the application tables (the check logic was already correct). **Fix:** the detail now excludes it.

The route invariant is security-relevant. Without it, a battery reading with `journey_id NULL` could reference another user's route. A dedicated test covers this.

---

## 4. Verification Evidence

| Check | Command / method | Result |
|---|---|---|
| Backend build and all tests | `.\mvnw.cmd clean verify` (JDK 25.0.4, Docker 29.7.2) | **43 tests, 0 failures, 0 errors, 0 skipped**; BUILD SUCCESS |
| Hibernate mapping validation | `ddl-auto: validate` in every integration context | PASS |
| Cloud path rehearsal on `supabase/postgres:17.12.0.005` (supautils active) | `verify_readonly` → `step3_provision` → closed-window migrate (rejected) → open window → `migrate` profile (V1–V5 + callback) → cloud P001 → close window → `verify_readonly` → `supabase` profile app as runtime → `auth.users` delete cascade → R2 + P001 re-apply → R1 refusal | Pre: 7 PASS / 20 N/A. Post-provision: 24 PASS / 3 N/A. **Post-migration: 27 PASS, 0 FAIL**. App health `UP` as `evora_app_runtime`. Cascade removed profile and vehicle. R1 aborted (`schema evora contains 12 object(s)`) |
| Existing local volume upgrade | Restore of a read-only `pg_dump` of `evora_dev` → `01` → `02` (run twice: idempotent) → `migrate` profile → `p001-local` → `dev` profile role-separated | 4 migrations applied on top of V1; all objects owned by `evora_migrator`; FK present; runtime denied on history; health `UP` |
| Default single-user dev mode (unchanged behaviour) | Same dump restore, `dev` profile as `evora_app` | 4 migrations applied, callback no-op, health `UP` |
| Compose file | `docker compose config --quiet` | valid; init mount read-only |
| Frontend | `npm ci` + `npm run typecheck` | PASS (engine warning: Node 24 vs required 22) |

All container tests used disposable containers. `evora-postgres-dev` and the `evora_postgres_data` volume were only read (one `pg_dump`); their state is unchanged.

---

## 5. Remaining Owner Actions

1. **Approve and run cloud provisioning.** Follow [database/security/README.md](./database/security/README.md) §2, steps 1–3: audit, `step3_provision.sql` via `psql` as `postgres`, set passwords with `\password`, then audit again (expect 24 PASS / 3 N/A).
2. **Approve and run the first migration window.** Runbook §2 step 4 and §3: open the window, run the `migrate` job as `evora_migrator.<project-ref>`, run P001, close the window, then audit (expect 27 PASS / 0 FAIL).
3. **Switch runtime credentials.** Set `SUPABASE_DATABASE_USERNAME=evora_app_runtime.<project-ref>` and its password in `backend/.env`, replacing the administrator `postgres.<project-ref>` login.
4. **Dashboard checks.**
   - `evora` must **not** be listed in *Project Settings → Data API → Exposed schemas*.
   - Confirm in *Authentication → JWT Keys* that the current signing key is the ES256 key (needed for Phase 3).
5. **Optional local upgrade.** To make the existing local volume role-separated, follow runbook §4. The default single-user mode keeps working without it.
6. **Frontend follow-up (Phase 4).** `frontend/.env.example` sets `EXPO_PUBLIC_API_BASE_URL` to port `3000`, but the backend listens on `8080`.

---

## 6. Known Limitations and Risks

- The live Supabase project has not been changed. All cloud evidence comes from the official Supabase PostgreSQL image, not the hosted project. Supavisor pooler behaviour is only partially covered: the expired-login rejection was observed on PostgreSQL directly.
- `rollback_r1_provisioning.sql` applies only before migrations. There is no automated teardown once `V1`–`V5` exist; recovery is forward-only (new migrations).
- `sync_version` semantics and conflict handling are deferred to the Phase 4 sync protocol.
- Ownership enforcement in services and JWT `sub` extraction are Phase 3. The repositories already restrict user-owned reads to owner-scoped methods.
