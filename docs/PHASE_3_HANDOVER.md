# EVORA — Phase 3 Final Handover (Authentication, Core REST APIs, Catalogue, Account Deletion)

**Date:** 2026-12-07 · **Prepared for:** Krishna (project owner) · **`main` at writing:** `91b8b67` (PR #11 merge)
· **Work branch:** `feature/phase3-completion` (commit `10c5cb9`, PR #12) · **Final status:** **BLOCKED** on owner approvals (§2, §18)

---

## 1. Executive summary

Every Phase 3 deliverable is implemented and verified:
- Keycloak sign-in and token validation, and every owner-scoped API (profiles, vehicles, stations, journeys and
  routes, charging sessions, battery readings).
- The verified battery-spec catalogue (decision D1): 30 Tata Motors and Mahindra specifications with 68 sources,
  shipped as Flyway `V6` (schema) and `V7` (data).
- Account deletion (decision D2): `DELETE /api/v1/me`, then Keycloak's own `delete_account` action.
- Security fixes: VIN unique per owner, so another account's VIN is not revealed; a 1 MiB request-size cap.

Evidence:
- `.\mvnw.cmd -B clean verify` passes **153 tests, 0 failures, 0 errors, 0 skipped**.
- A live run against real Keycloak 26.8.2 and PostgreSQL 17 passes **51/51** flow checks and **20/20**
  account-deletion checks.
- The frontend type-checks and builds.

Phase 3 is **not closed**, because three things need the owner and cannot be done by the agent:
1. **O1:** review and merge the Phase 3 completion PR.
2. **O2:** approve migrating the local development database from `V1` to `V7`. A verified backup exists.
3. **O3:** stop the leftover `angry_newton` container and rotate the former Supabase database password.

No implementation work is left. Phase 4 has not started.

## 2. Final Phase 3 status

**BLOCKED.** Implementation and automated verification are finished. The acceptance checklist (§13 of the master
prompt, reproduced at the end of this report) still has three open items that need owner permission: "PR merged",
"main contains all approved Phase 3 work" and "actual development database reaches V7".

| Item | Status | Evidence |
|---|---|---|
| Auth, profiles, vehicles, stations, journeys/routes, sessions, readings | VERIFIED COMPLETE | §6, §13 |
| D1 battery-spec catalogue (V6 + V7) | VERIFIED COMPLETE (on branch) | §7–§9, §13 |
| D2 account deletion | VERIFIED COMPLETE (on branch) | §11, §13 |
| Security fixes (VIN privacy, request-size cap) | VERIFIED COMPLETE (on branch) | §12 |
| Merge to `main` | BLOCKED — owner (O1) | §3 |
| Local dev database at V7 | BLOCKED — owner (O2) | §10 |
| `angry_newton`, Supabase password | BLOCKED — owner (O3) | §16, §17 |
| Documentation | VERIFIED COMPLETE (on branch) | §20 and the list at the end |

## 3. Git integration (PR #9, #10, #11 and this branch)

| Item | Result |
|---|---|
| PR #10 (charging sessions, battery readings) | Merged into `feature/phase3-stations-journeys` as `3a03d8b` (2026-12-07 16:17:15 UTC) |
| PR #9 (stations, journeys, routes) | Merged into `main` as `356c6aa` (16:17:41 UTC), after #10, so it carried #10 in. `main`'s tree equals PR #10's head `528ec08` |
| PR #11 (verification tests and first handover) | Merged by the owner into `main` as `91b8b675ab18ddcbf2e2cf9b0ae4d8b9678890b7` (16:42:50 UTC). Base `main`, head `chore/phase3-verification` |
| This work | Branch `feature/phase3-completion` from `91b8b67`: commit `10c5cb9`, plus this report's evidence update. **PR #12** to `main`, open; awaiting the owner's review and merge (O1) |
| Destructive Git operations | **None.** No force-push, rebase of shared history, branch deletion or agent-side merge |

## 4. Final `main` commit hash

`main` is `91b8b67` today. It will hold all approved Phase 3 work once the owner merges the completion PR (O1);
the merge commit is created by that merge.

## 5. Authentication architecture

- **Identity provider:** Keycloak 26.8.2, realm `evora` (`backend/keycloak/evora-realm.json`), run by
  `backend/compose.yaml`. Self-registration, login, password hashing (policy: 12–128 characters, not the username
  or e-mail) and brute-force lockout all happen in Keycloak. The API has no register or login endpoint, and the
  database stores no credentials (live check: 0 password-like columns in `evora`).
- **Client:** public client `evora-mobile`, authorization code flow with PKCE `S256` only. No implicit flow, no
  password grant, no service account. Redirect URIs `evora://*`, `exp://*`. An audience mapper adds `evora-api`
  to access tokens only.
- **API:** an OAuth2 resource server (`SecurityConfig`, `OidcJwtDecoders`). It checks the signature via JWKS
  (RS256/ES256 only), `iss`, `aud ∋ evora-api`, expiry, and a UUID `sub`. It fails closed when the JWKS URI is
  blank. It is stateless (no session cookie) and sends hardened security headers.
- **Lifetimes:** access token 300 s, SSO idle 30 min, SSO maximum 10 h.
- **Logout:** ends the Keycloak session and revokes the refresh token (verified live). An access token issued
  before logout is accepted until it expires (≤ 300 s). This is documented, accepted behaviour for a stateless API.
- **Deleted accounts:** blocked at once by the tombstone check, even with an unexpired token (§11).
- **Account deletion support:** the realm enables the `delete_account` required action and gives every user
  `account/delete-account` through `default-roles-evora`. All 14 Keycloak default required actions are listed
  explicitly, because a partial list would replace them on import (found and fixed with a throwaway Keycloak probe).

## 6. API implementation summary

Full endpoint table: [`backend/README.md`](../backend/README.md#rest-api-apiv1). Contract: `GET /v3/api-docs`
(`dev` profile).

| Area | Delivered |
|---|---|
| Profile | `GET/PATCH /api/v1/me` (created on first use, id = token `sub`); `DELETE /api/v1/me?confirm=true` (§11) |
| Vehicles | CRUD, soft delete, default-vehicle handling, VIN unique per owner |
| Battery-spec catalogue | `GET /api/v1/battery-specs?category=&make=&model=` with sources; `GET /api/v1/battery-specs/{id}` |
| Stations | Bounding-box search (≤ 2° per side), connector and power filters, `limit` ≤ 200 with `truncated`, detail |
| Journeys and routes | CRUD with soft delete; plan edits only while `PLANNED`; enforced status transitions; offline times; versioned route snapshots with exactly one selected |
| Charging sessions | Planned, live or logged afterwards; enforced transitions; stamped or offline times; late corrections; soft delete |
| Battery readings | Atomic batches of 1–500 with idempotent retries; vehicle window, journey series, latest, single read; append-only |
| Cross-cutting | RFC 9457 problem details; `403 Account deleted`; `413` above 1 MiB; owner always from the token |

## 7. Battery-spec catalogue coverage

Source of truth: [`docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md`](catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md)
(status: approved and implemented). The `V7` generator is in `docs/catalog/generator/`; regenerating `V7` from it
was verified byte-identical.

**30 rows in `V7`** (14 status A, 16 status B), all `FOUR_WHEELER`, all with `verified_on` 2026-12-07:

| Make | Model (generation) | Capacities (kWh) |
|---|---|---|
| Tata Motors | Tigor EV (Extended range 2019; Ziptron 2021) | 21.5; 26 |
| Tata Motors | XPRES-T EV (fleet 2021) | 16.5, 21.5 |
| Tata Motors | Tiago.ev (Gen 1 2022) | 19.2, 24 |
| Tata Motors | Nexon EV (Gen 1 / Prime) | 30.2 |
| Tata Motors | Nexon EV MAX (2022) | 40.5 |
| Tata Motors | Nexon.ev (All-new 2023; 45 from 2024) | 30, 40.5; 45 |
| Tata Motors | Punch.ev (acti.ev 2024) | 25, 35 |
| Tata Motors | Curvv.ev (acti.ev 2024) | 45, 55 |
| Tata Motors | Harrier.ev (acti.ev+ 2025) | 65 RWD, 75 RWD, 75 AWD (QWD) |
| Tata Motors | Sierra.ev (2026) | 63 |
| Mahindra | XUV400 (launch 2023; Pro 2024) | 34.5, 39.4; 34.5, 39.4 |
| Mahindra | BE 6 (INGLO 2024) | 59, 79 |
| Mahindra | XEV 9e (INGLO 2024) | 59, 79 |
| Mahindra | XEV 9S (2025) | 59, 70, 79 |

Totals: Tata Motors 19, Mahindra 11. Different generations with the same capacity are separate rows; for example,
Nexon EV MAX 40.5 kWh at 453 km and Nexon.ev 40.5 kWh at 465 km. The duplicate rule is
`(make, model, generation, drive_layout, nominal_capacity_kwh, model_year)`, case-insensitive, for verified rows.

## 8. Sources and unresolved data gaps

- **68 source links**, all `https://` manufacturer pages or documents, each with title, publisher, dates, the
  fields it supports and an evidence note.
- **Never estimated:** `usable_capacity_kwh`, `nominal_voltage_v` and `baseline_efficiency_wh_per_km` are `NULL` in
  every row, because no manufacturer source states them. Consumers needing an efficiency baseline must get it
  from user data (Phase 5), not from the catalogue.
- **Range `NULL` (6 rows):**
  - Conflicting official figures: BE 6 59 kWh (556 vs 535 km), XEV 9e 59 kWh (542 vs 522 km), XUV400 Pro
    34.5 kWh (375 vs 359 km). Both figures are kept in the evidence notes. The XUV400 Pro conflict was found
    during the final source verification.
  - No certified figure: Harrier.ev 65, Sierra.ev 63, Tiago.ev 19.2 (estimated only).
- **Superseded figure kept as evidence:** Nexon EV MAX launch range 437 km (current certified figure 453 km).
- **Not directly comparable:** Curvv.ev ranges are MIDC Part 1 only. Every range carries its test cycle as
  published.
- **On hold (5 rows, not in `V7`):** Tigor.ev 2022 (image-only source), Sierra.ev 75 kWh (RWD/QWD split unknown),
  BE 6 "SPORTEQ" 59/70/79 kWh (undated FAQ only).
- **Excluded models:**
  - The 2017–2019 Tigor EV fleet version, Mahindra e2o / e2oPlus, e-Verito and eKUV100: no official capacity found.
  - Later Tata persona refreshes: their pages (`ev.tatamotors.com`, `ev.tata.cars`) refuse automated reads.
- **Not covered at all:** two-wheelers, three-wheelers, commercial EVs and other makes (MG, BYD, Hyundai, …).
  Adding them is new data work through a new migration.

## 9. V1–V7 migration details

| Version | Content | Phase |
|---|---|---|
| `V1` | Schema `evora` | 1 |
| `V2` | `user_profiles`, `vehicle_battery_specs`, `vehicles` | 2 |
| `V3` | `charging_stations`, `charging_connectors` | 2 |
| `V4` | `journeys`, `journey_routes`, `charging_sessions` | 2 |
| `V5` | `battery_consumption_records` | 2 |
| `V6` | Catalogue provenance columns, `vehicle_battery_spec_sources`, `deleted_accounts`, per-owner VIN index, catalogue key with generation and drive | 3 |
| `V7` | Data: 30 specs and 68 sources (fixed UUIDs, plain `INSERT`s that fail rather than duplicate) | 3 |

- `V1`–`V5` are unchanged; the Flyway checksums are untouched.
- `V6` only adds objects or relaxes constraints: three `NOT NULL`s dropped, two unique indexes swapped. Nothing
  is dropped.
- Verified by:
  - **Fresh database:** `V1`–`V7` in every Testcontainers run (`MigrationIntegrationTest`) and in the live run
    (`1:true … 7:true`).
  - **Existing `V5` database with data → `V7`:**
    `CatalogAndUpgradeMigrationIntegrationTest.anExistingV5DatabaseWithDataUpgradesToV7Intact`, run on a separate
    database. Every row survives, and two accounts can then share a VIN.
  - **Hibernate:** `ddl-auto: validate` passes at startup.
- Design reference: `backend/docs/DATABASE_DESIGN.md` §10.

## 10. Actual development database status

**Unchanged: `V1` only.** Container `evora-postgres-dev`, database `evora_dev`, login `evora_app`.

| Check (read-only, 2026-12-07) | Result |
|---|---|
| Flyway history | One row: `V1`, checksum `2100649135`, success. Matches the file; no drift |
| Application tables | None; `flyway_schema_history` is the only table in `evora`. No user data exists |
| Size | 7606 kB |
| Backup | `%USERPROFILE%\evora-backups\evora_dev-20261207-230654-pre-v7.dump` (`pg_dump -Fc`), 2862 bytes, SHA-256 `17381C46E4D2D7C935DDA9876C9640E21A07EBAD7F5ED9B7AFAB133102B43A93` |
| Backup verified | Restored into a disposable PostgreSQL 17 container: restore exit 0, Flyway history `V1` with the same checksum. The container was removed afterwards |

The migration to `V7` waits for approval O2 (§18). It runs through Flyway with the `dev` profile, with no manual
SQL. After it, the checks in §18 must pass before the database is reported as `V7`.

## 11. Account deletion workflow

Full description: [`docs/ACCOUNT_DELETION.md`](ACCOUNT_DELETION.md).

1. The app asks for explicit confirmation.
2. `DELETE /api/v1/me?confirm=true` runs one transaction:
   - takes a per-subject advisory lock;
   - deletes the profile, which cascades to vehicles, journeys, routes, sessions and readings;
   - writes the tombstone `evora.deleted_accounts(subject_id, deleted_at)`.

   It returns `{evoraDataDeleted: true, deletedAt, identityAccountDeleted: false, identityAccountAction: "delete_account"}`.
   The response never claims the identity was deleted.
3. The app opens Keycloak's `kc_action=delete_account`. Keycloak asks for the password again, shows its
   confirmation page and deletes the user. Keycloak 26.8.2 then shows its sign-in page instead of redirecting
   to the app (observed live).
4. The app wipes its local data and tokens.

Behaviour:
- **Immediate:** there is no grace period and no restore.
- **Idempotent:** a repeated call returns the original `deletedAt`.
- **Rollback:** a database failure rolls back everything (tested with an injected failure).
- **Locked out:** after step 2, any token for that subject gets `403 Account deleted`, and no profile can be
  recreated.
- **Recovery:** if step 3 is abandoned, the user can sign in to Keycloak but sees no EVORA data. Running step 3
  later completes the deletion (verified live).
- **No admin secret:** the API never calls the Keycloak admin API.
- **Retention:** no legal, audit or operational retention requirement is documented anywhere in the project.
  The only things kept are the opaque subject id with its timestamp, one INFO log line, and pre-existing backups.
  A legal review (for example under India's DPDP Act) before production is an owner decision.

## 12. Security review findings

**Previously reported risks:**

| # | Risk | Verified | Severity | Resolution |
|---|---|---|---|---|
| 1 | VIN conflict revealed another account's VIN | Yes: the V2 global index gave `409` across accounts | Medium (enumeration and privacy) | **Fixed.** `V6` `uq_vehicles_user_vin`. Another account's VIN is neither revealed nor blocking (`VehicleApiIntegrationTest.anotherAccountsVinIsNeitherRevealedNorBlocking`). Same-owner duplicates still give the fixed `409` text |
| 2 | No API rate limit | Yes | Low locally, Medium in production | **Deferred to hosting.** Keycloak brute-force protection covers login. Request-rate limits belong in the reverse proxy or gateway, which is part of the undecided production hosting. Adding an in-process limiter now would need a shared store once there is more than one instance |
| 3 | No request-size cap | Yes | Medium (memory exhaustion) | **Fixed.** `RequestSizeLimitFilter`: 1 MiB default (`evora.http.max-request-body-bytes`), checked against `Content-Length` and while streaming chunked bodies. Answers `413` before authentication (`RequestSizeLimitIntegrationTest`, `RequestSizeLimitFilterTest`) |
| 4 | Access token valid ≤ 5 min after logout | Yes (live observation) | Low | **Accepted and documented** (`backend/README.md`, §5). Deleted accounts are blocked immediately by the tombstone |
| 5 | Keycloak in `start-dev` | Yes | Not production-ready by design | **Documented as local only** (`docs/TECH_STACK.md`, §21). A production Keycloak is a hosting decision |

**Full review:**

| Area | Finding |
|---|---|
| Authentication | Every `/api/v1/**` route except health needs a valid access token. 11 kinds of bad token are rejected in tests; the live run confirmed this with real tokens |
| Authorization / IDOR | Every read and write is scoped by the token `sub`. Another user's record → `404`; another user's id in a body → `400`; filters on another user's ids → empty. Composite FKs enforce the same rule in the database |
| Password handling | Only Keycloak handles passwords. No credential columns exist; the API logs contain no tokens or passwords (live: 0 lines) |
| CORS | Off unless exact origins are configured |
| SQL injection | Derived queries and parameterised JPQL. The four native queries (profile insert, lock, delete, tombstone insert) use bound parameters only |
| Error leakage | Problem details only; fixed texts for `409` and `500`; no stack traces or SQL (tested) |
| Sensitive logging | The deletion log line contains only the subject UUID. API log `ERROR` lines in the live run: 0 |
| Batch limits | 500 readings per upload (`501` → `400`, live); 1 MiB body cap |
| Transactions | One transaction per request. Batch atomicity and deletion rollback are tested |
| Account deletion | §11. Race-safe against profile resurrection (advisory lock and `WHERE NOT EXISTS` tombstone) |
| Database access | Only `evora_app`, which owns the schema; `PUBLIC` has no access. Separate migration and runtime roles are a Phase 6 item |
| Client-id reuse | Reusing a UUID that another user owns gives `409` without data. Random UUIDs cannot be guessed, so this is accepted as Low |
| Unverified specs | A vehicle may reference any existing spec id, including unverified ones. Only operators write that table: Low |
| Frontend advisories | 3 moderate (`minimatch` in Expo build tooling); not shipped in the app bundle path that CI audits |

**No critical or high-severity issue is unresolved.**

## 13. Backend test results

| Command | Result |
|---|---|
| `backend> .\mvnw.cmd -B clean verify` (JDK 25.0.5, Docker running, 2026-12-07, after all changes) | **Exit 0 — 153 tests, 0 failures, 0 errors, 0 skipped** |
| `powershell -ExecutionPolicy Bypass -File backend\e2e\Run-Phase3E2E.ps1` (live; committed harness, run from a folder outside the repository so no `.env` was read) | **Exit 0 — 51/51 flow checks, 20/20 deletion checks**; both clients exit 0; Flyway `1:true … 7:true`; 30 `V7` rows; 2 tombstones; 0 password-like columns; 0 token or password log lines; 0 `ERROR` log lines |

Per suite:
- **API:** `ApiSecurityIntegrationTest` 17, `ApiErrorHandlingIntegrationTest` 4, `ProfileApiIntegrationTest` 4,
  `VehicleApiIntegrationTest` 11, `StationApiIntegrationTest` 14, `JourneyApiIntegrationTest` 10,
  `ChargingSessionApiIntegrationTest` 18, `BatteryRecordApiIntegrationTest` 12, `BatterySpecCatalogApiIntegrationTest` 6,
  `AccountDeletionApiIntegrationTest` 6, `RequestSizeLimitIntegrationTest` 2.
- **Database:** `MigrationIntegrationTest` 7, `ReferentialIntegrityIntegrationTest` 13, `RepositoryIntegrationTest` 6,
  `CatalogAndUpgradeMigrationIntegrationTest` 9.
- **Other:** `OidcJwtDecodersTest` 6, `CorsConfiguredIntegrationTest` 2, `RequestSizeLimitFilterTest` 3, plus 3 unit
  and context tests.

Coverage of the master prompt's list: authentication, profiles, vehicles, stations, journeys, routes, charging
sessions, battery readings, battery catalogue, account deletion, cross-user isolation, Flyway `V1`–`V7`,
database integration, transaction rollback and security behaviour are each exercised by the suites above.

## 14. Frontend test and build results

Run on 2026-12-07 with Node 22.23.5:

| Command (`frontend>`) | Result |
|---|---|
| `npm ci` | Exit 0 |
| `npm run typecheck` | Exit 0 |
| `npm audit --audit-level=high` | Exit 0. 3 moderate advisories (`minimatch` via `@expo/fingerprint`); npm's only fix is an Expo major upgrade, which was not done |
| `npx expo export --platform android` | Exit 0 (Hermes bundle) |
| Lint | Not available: no `lint` script or ESLint configuration exists |
| Automated tests | None exist |

The app is **not connected to the API**. There is no API client, no sign-in and no SQLite. That is Phase 4 (§20).

## 15. GitHub CI results

The workflow `.github/workflows/ci.yml` has two jobs:
- **Backend:** `./mvnw -B clean verify` on Java 25.
- **Frontend:** `npm ci`, typecheck, and `npm audit --omit=dev --audit-level=high`.

| Run | Result |
|---|---|
| PR #11 (run 47868675508) | Backend pass (37 s), Frontend pass (26 s) |
| `main` after merging PR #11 (run 47869841126) | success |
| `main` after merging PR #9 (run 47864641519) | success |
| PR #12, commit `10c5cb9` (run 47883428710) | Backend **pass** (38 s), Frontend **pass** (30 s) |

## 16. Supabase dependency status

- **Code and configuration:** no source, configuration, `pom.xml` or workflow references Supabase
  (`git grep -i supabase` outside documentation: 0 matches).
- **Startup without Supabase:** the API started and passed the live run with no `.env` file and no `SUPABASE_*` variable present (committed harness, run outside the repository).
- **Local `.env`:** the six unused `SUPABASE_*` lines and two Supabase comments were removed from `backend/.env`.
  - They were moved to `backend/.env.supabase-removed-20261207.bak`, which `.gitignore` excludes and which was
    not committed.
  - The remaining variables are `POSTGRES_*` and `DB_*` only.
  - `.env.example` had no Supabase references.
- **Live credential:** the removed lines included the password of the database in the **live Supabase cloud
  project**. Removing them locally does not change that project. **Recommendation:** the owner resets that
  database password in the Supabase dashboard (or deletes the project, if it is no longer needed), then deletes
  the `.bak` file (O3). The agent did not connect to Supabase and did not rotate anything.
- **Documentation:** Supabase now appears only in historical notes and in the archived cleanup script
  `backend/docs/archive/supabase/`, which was not executed.

## 17. Docker container inspection (`angry_newton`)

| Property | Finding |
|---|---|
| Container | `angry_newton`, id `ce41272c85cb…`, image `postgres:17-alpine`, created 2026-12-06 14:15:05 UTC, up about 28 h |
| Command | `sh`, interactive; the only process is `sh`. **No PostgreSQL server is running** |
| Lifecycle | `AutoRemove=true`, restart policy `no` |
| Network | Default bridge only (172.17.0.2); **no published ports** |
| Mounts | `backend/.env` read-only at `/tmp/.env`; one anonymous volume at the PGDATA path, which is **empty** (0 files) |
| Dependencies | None: no compose project, no link, and no other container or the API refers to it |

**Assessment:** a disposable diagnostic shell from an earlier session (it was used to read `.env` values). It
holds no database or project data. However, it has a read-only view of `.env`. Stopping it also removes it and
its empty anonymous volume (because of `AutoRemove`). **Not stopped: waiting for the owner's confirmation (O3).**

Other containers:
- `evora-postgres-dev`: the dev database; healthy and untouched.
- `truck_go_web`, `truck_go_db`, `backend-api-1` (exited 11 days ago): unrelated to EVORA; untouched.

No Docker volume was deleted.

## 18. Outstanding owner approvals

Each item needs the owner's explicit approval. Run commands in Windows PowerShell 5.1, one at a time.

**O1 — Merge the Phase 3 completion PR.** Review the diff and confirm that both CI jobs are green, then merge on
GitHub. The agent never merges.

**O2 — Migrate the local development database from `V1` to `V7`** (after O1, from `main`). The backup in §10 is
verified. Exact command, from `EVORA\backend`, with Docker running and `evora-postgres-dev` healthy:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Flyway applies `V2`–`V7` at startup as `evora_app`; nothing is dropped. Stop the API with `Ctrl+C` once the log
shows `Started EvoraBackendApplication`. Then verify:

```powershell
docker exec evora-postgres-dev psql -X -U evora_app -d evora_dev -c "SELECT version, success FROM evora.flyway_schema_history ORDER BY installed_rank;"
```

Expected: `1` to `7`, all `t`.

```powershell
docker exec evora-postgres-dev psql -X -A -t -U evora_app -d evora_dev -c "SELECT (SELECT count(*) FROM pg_tables WHERE schemaname='evora') AS tables, (SELECT count(*) FROM evora.vehicle_battery_specs WHERE is_verified_catalog) AS specs, (SELECT count(*) FROM evora.vehicle_battery_spec_sources) AS sources, (SELECT count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE n.nspname='evora' AND c.contype='f') AS foreign_keys;"
```

Expected: 12 tables (11 plus `flyway_schema_history`), 30 specs, 68 sources, and every foreign key from the design
document. If anything fails, restore with `pg_restore` from the backup and report it. Do not retry by resetting.

**O3 — Clean-up:**
1. Stop the leftover container: `docker stop angry_newton`. It removes itself and its empty anonymous volume.
2. Reset the former Supabase database password in the Supabase dashboard, or decide to delete the live project.
   Then delete `backend\.env.supabase-removed-20261207.bak`.

## 19. Known limitations

- The mobile app does not use the API yet (Phase 4).
- **Catalogue data:**
  - The station catalogue is empty until a station feed is imported (not Phase 3 scope).
  - The battery-spec catalogue covers 30 Tata Motors and Mahindra four-wheeler packs only. Usable capacity and
    efficiency are unknown for all of them.
- **Tokens:** an access token stays valid for ≤ 5 minutes after sign-out.
- **Not production-ready yet:**
  - No API rate limiting.
  - Keycloak runs in `start-dev` over HTTP.
  - One database login owns the schema.
- **Keycloak behaviour:**
  - After the delete-account confirmation, Keycloak shows its sign-in page instead of redirecting to the app.
  - Realm changes reach an existing Keycloak only through the admin console or by recreating its volume
    (`docs/ACCOUNT_DELETION.md` §6). No EVORA Keycloak volume exists yet on this machine, so the first
    `docker compose up` imports the new realm.
- **Frontend tooling:** no lint, no tests; 3 moderate advisories in Expo build tooling.
- **Untested at scale:** large reading histories have no paging cursor beyond `limit` and `truncated`.

## 20. Phase 4 handover

**Phase 4 has not started.** The current frontend is the design-system baseline (`frontend/README.md`).
Architecture reference: `frontend/docs/FRONTEND_ARCHITECTURE.md`. Its sections 6 and 11 must be reconciled with
the decisions below before coding.

1. **Connecting the app to the backend**
   - Build a typed API client for `/api/v1`. Generate the types from `GET /v3/api-docs`, and validate responses
     at runtime as the architecture document requires.
   - Parse RFC 9457 problem details, including `errors[]`. Handle `400`, `401`, `403 Account deleted`, `404`,
     `409`, `413` and `500`. The architecture document's mention of `422` and Spring's default error JSON does not
     apply: the API never sends them.
   - Configure the base URL through `EXPO_PUBLIC_API_BASE_URL`. A phone on the LAN needs the matching
     `KEYCLOAK_URL` and `EVORA_JWT_*` settings (`backend/README.md`).
2. **Keycloak login and registration**
   - Use the system browser with authorization code + PKCE against client `evora-mobile`. Registration uses
     Keycloak's hosted page.
   - **Required:** add `"scheme": "evora"` to `app.json`. It is absent today, and the realm only allows
     `evora://*` and `exp://*` redirects.
   - Keep tokens only in secure storage.
   - Sign-out calls the end-session endpoint with the refresh token.
   - **Decision needed:** the architecture document assumes core features work without an account. The API
     requires a token for everything, including the catalogues. Choose one before Phase 4 coding:
     - require sign-in;
     - publish read-only catalogue endpoints;
     - ship a catalogue snapshot with the app.
   - **Decision needed:** whether to request `offline_access`, so that offline trips longer than the 10 h SSO
     maximum do not force a new sign-in.
3. **Vehicle and battery-spec selection**
   - The vehicle set-up screen drives `GET /battery-specs?make=&model=`: choose make, then model, then variant.
   - Show generation, launch date, capacity, drive layout, and range with its test cycle.
   - Show `null` as "not published", never as 0.
   - Show the sources on request.
4. **Charging session screens**
   - Planned, live and logged-afterwards sessions, with the status transitions in `backend/README.md`.
   - Offline start and end times; late corrections.
5. **Journey screens**
   - Plan, edit while `PLANNED`, and move through the status lifecycle.
   - Handle route snapshots and route selection.
   - Route computation itself is not built (a later phase).
6. **Battery reading screens**
   - Manual SoC entry and batched upload (≤ 500 per batch, client UUIDs, safe retry).
   - Latest reading, vehicle and journey series with `truncated`.
7. **Offline synchronization**
   - SQLite store and outbox using client UUIDs, `syncVersion`, `clientUpdatedAt` and soft-delete tombstones.
   - Define the conflict policy and the tombstone download.
   - Treat `403 Account deleted` as "wipe local data and offer to finish the Keycloak deletion".
   - Account deletion screen: the two steps in `docs/ACCOUNT_DELETION.md` §2.
8. **Frontend automated tests**
   - Add `jest-expo` and React Native Testing Library, after an SDK 58 compatibility check with
     `npx expo install --check`.
   - Add ESLint (`npx expo lint`).
   - Add the Android bundle export to CI.

## 21. Production hosting decisions still deferred

None of these is a Phase 3 requirement. Each must be settled before any deployment (Phase 6):
- **Where it runs:** the API, PostgreSQL 17 (self-hosted or managed) and Keycloak. Add TLS termination, network
  isolation, and rate limiting at the proxy or gateway.
- **Production Keycloak:** `start` mode with HTTPS, a hostname and its own database. Add SMTP so e-mail
  verification and password reset can be enabled.
- **Database roles:** separate migration and runtime roles; least-privilege grants.
- **Backups and disaster recovery:** database and Keycloak backups, point-in-time recovery, recovery-point and
  recovery-time targets, and backup and log retention periods (they also bound how long deleted users' data
  survives in backups).
- **Monitoring and logging:** health and metrics, centralised logs, alerting.
- **Secrets:** a secret store instead of `.env`, plus a rotation policy.
- **Scaling:** stateless API instances, a connection-pool budget, and time partitioning of
  `battery_consumption_records` if volume requires it.
- **Deployment:** an image pipeline, migration step and rollback.
- **Legal:** data-protection review of deletion and retention.

---

## Acceptance checklist (master prompt Part 13)

| Group | Item | Result |
|---|---|---|
| Git | PR #9 integrated | ✅ `356c6aa` |
| Git | PR #10 integrated | ✅ `3a03d8b` (carried in by #9) |
| Git | PR #11 reviewed and merged | ✅ merged by owner, `91b8b67` |
| Git | Main contains all approved Phase 3 work | ⏳ after O1 (completion PR) |
| Git | No destructive Git operation | ✅ |
| Backend | Auth, profiles, vehicles, stations, journeys, routes, sessions, readings, catalogue, deletion, ownership | ✅ 153 tests and live run |
| Database | V1–V5 preserved | ✅ files unchanged; checksum of dev `V1` matches |
| Database | V6 schema migration works | ✅ |
| Database | V7 catalogue migration works | ✅ |
| Database | Fresh database migration passes | ✅ |
| Database | Existing V5 migration passes | ✅ (test on a populated V5 database) |
| Database | Actual dev database reaches V7 after approval | ⏳ O2 |
| Database | Existing data preserved | ✅ in the upgrade test; dev DB has no data and a verified backup |
| Security | Cross-user access prevented; authentication and authorization enforced | ✅ |
| Security | Account deletion verified | ✅ |
| Security | VIN privacy reviewed | ✅ fixed |
| Security | Request limits reviewed | ✅ 1 MiB cap; rate limit deferred to hosting |
| Security | Token invalidation behaviour documented | ✅ |
| Security | No critical unresolved vulnerability | ✅ |
| Frontend | Typecheck, build, Android bundle pass | ✅ |
| Frontend | Phase 4 boundary documented; no false integration claim | ✅ §20 |
| Docs | Handover, roadmap, stack, database, API, Phase 4 requirements updated | ✅ |
| Environment | No active Supabase dependency; unused variables removed | ✅ |
| Environment | `angry_newton` inspected | ✅ (stop awaits O3) |
| Environment | No unintended Docker data deletion; no secrets committed | ✅ |

## Documentation updated in this work

`README.md`, `backend/README.md`, `frontend/README.md` (new), `docs/TECH_STACK.md`, `docs/DEVELOPMENT_ROADMAP.md`,
`backend/docs/DATABASE_DESIGN.md` (§10 new), `docs/ACCOUNT_DELETION.md` (new),
`docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md` and its generator, and this report.
