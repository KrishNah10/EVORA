# EVORA — Phase 3 Handover (Authentication & Core REST APIs)

**Date:** 2026-12-07 · **`main` at handover:** `356c6aa` · **Status:** `BLOCKED` on two owner decisions (see [§9](#9-decisions-needed)).

All Phase 3 API code is on `main`. The API passes its automated tests and a live end-to-end run with real Keycloak sign-in. Two Phase 3 roadmap items are not done, and each needs something only the project owner can provide:
- **Battery-spec catalog data:** without it, nobody can create a vehicle outside tests.
- **Account deletion:** it needs product and data-retention decisions.

---

## 1. Git integration

| Item | Result |
|---|---|
| PR #8 (drop Supabase; PostgreSQL 17 + Keycloak) | Merged into `main` as `7306c78` |
| PR #10 (charging sessions, battery readings) | Merged into `feature/phase3-stations-journeys` as `3a03d8b` (2026-12-07 16:17:15 UTC) |
| PR #9 (stations, journeys, routes) | Merged into `main` as `356c6aa` (16:17:41 UTC), **after** #10, so it carried #10 in |
| Missing Phase 3 commits on `main` | **None.** `main`'s tree is identical to PR #10's head `528ec08` (`3ae290a…`), and `d0fd433` and `528ec08` are both ancestors of `main` |
| Integration actions | None needed. Local `main` was fast-forwarded (`--ff-only`); no merge, rebase, cherry-pick or force-push |

## 2. Implementation (what Phase 3 delivers)

| Area | Delivered | Notes |
|---|---|---|
| **Authentication** | Keycloak 26.8.2 realm `evora` (approved stack, `docs/TECH_STACK.md`). Self-registration, login, password hashing, brute-force lockout and token issuance happen in Keycloak. The API is an OAuth2 resource server and validates signature (RS256/ES256 via JWKS), `iss`, `aud ∋ evora-api`, expiry and a UUID `sub`. It fails closed when not configured | The API has no register or login endpoint by design, and the database stores no credentials. Sign-out ends the Keycloak session and revokes the refresh token. Access tokens live 5 minutes and stay valid until they expire (the API is stateless) |
| **Profiles** | `GET/PATCH /api/v1/me`. The profile is created on first use; its id is the token `sub` | Validated fields only; no account or credential data |
| **Vehicles** | CRUD with soft delete, default-vehicle handling and owner from the token | Needs a `batterySpecId` from the catalog (see §9) |
| **Stations** | Bounding-box search (≤ 2° per side), connector and power filters, `limit` ≤ 200 with a `truncated` flag, detail | Read-only shared catalog. Creating stations and importing a feed are not Phase 3 scope |
| **Journeys / routes** | CRUD with soft delete; plan edits only while `PLANNED`; enforced status transitions; offline times; versioned route snapshots with exactly one selected | |
| **Charging sessions** | Planned, live or logged afterwards; fixed transitions (`PLANNED → IN_PROGRESS/ABORTED/FAILED`, `IN_PROGRESS → COMPLETED/ABORTED/FAILED`); start and end stamped unless the phone sent them; corrections after completion; links can be replaced but never dropped by a partial update; a new station without a connector clears the connector; soft delete | |
| **Battery readings** | Atomic batch of 1–500 readings; safe retries by client id; vehicle time window (default 7 days), per-journey series, latest reading, single read | Append-only (no tombstone column) |

## 3. Database

- **PostgreSQL 17.11** (`postgres:17-alpine`). Flyway `V1`–`V5`, 9 tables in schema `evora`, Hibernate `ddl-auto: validate`.
- **Clean database:** `V1`–`V5` apply successfully in every Testcontainers run and in the live end-to-end run. Hibernate validation passes at startup.
- **Existing dev database (`evora-postgres-dev`), read-only check:** only `V1` is applied (2026-12-05), and its checksum `2100649135` matches the file. **No drift**, but `V2`–`V5` are pending. Flyway applies them on the next `dev` start; they only create objects. See owner action O1.
- **Integrity:**
  - Composite foreign keys make cross-user references impossible.
  - Column-list `ON DELETE SET NULL` and the deferred invariant triggers are covered by `ReferentialIntegrityIntegrationTest` (13 tests).
  - `user_profiles` is the cascade root.
  - Schema `evora` grants no `PUBLIC` access (`MigrationIntegrationTest`).
- **Credentials:** no column in `evora` holds passwords, hashes or secrets (checked live: 0 such columns).

## 4. Frontend integration

- The Expo / React Native app is still the Phase 0 design-system baseline with a status screen. It has **no API client and no screens connected to the API**. Per the approved roadmap, that integration (Keycloak sign-in with PKCE, SQLite, sync) is **Phase 4**, so the API contract is ready but not yet consumed.
- No Supabase code or packages exist in the frontend.
- Build checks: see §5.

## 5. Testing (exact commands and results)

| Command (Windows, from the folder shown) | Result |
|---|---|
| `backend> .\mvnw.cmd -B clean verify` (JDK 25, Docker running) | **Exit 0 — 126 tests, 0 failures, 0 errors, 0 skipped** |
| `frontend> npm ci --no-fund` (Node 22.23.5) | Exit 0 |
| `frontend> npm run typecheck` | Exit 0 |
| `frontend> npm audit --omit=dev --audit-level=high` | Exit 0. 3 **moderate** advisories, all `minimatch` via `@expo/fingerprint` (build tooling); npm's only fix is an Expo major-version change |
| `frontend> npx expo export --platform android --output-dir <temp>` | Exit 0 (Hermes bundle produced) |
| GitHub Actions CI on PR #10 (run 47864119941) | Backend ✓ (120 tests at that commit), Frontend ✓ |
| Live end-to-end run (below) | **51 / 51 checks passed** |

**The frontend has no automated test suite.** Typecheck, audit and the bundle build are its only gates today.

**Backend suites:**
- API: `ApiSecurityIntegrationTest` 17, `ApiErrorHandlingIntegrationTest` 4, `ProfileApiIntegrationTest` 4, `VehicleApiIntegrationTest` 10, `StationApiIntegrationTest` 14, `JourneyApiIntegrationTest` 10, `ChargingSessionApiIntegrationTest` 18, `BatteryRecordApiIntegrationTest` 12.
- Database: `MigrationIntegrationTest` 7, `ReferentialIntegrityIntegrationTest` 13, `RepositoryIntegrationTest` 6.
- Other: `OidcJwtDecodersTest` 6, `CorsConfiguredIntegrationTest` 2, plus 3 unit and context tests.

**Live end-to-end run.** It used throwaway containers and touched neither the dev database nor `.env`.
- **Setup:** Keycloak 26.8.2 with the committed realm, the packaged API jar (`dev` profile) and an empty PostgreSQL 17. The two empty catalogs got clearly labelled `E2E-TEST-ONLY` rows.
- **Sign-up and sign-in:** registration and login went through Keycloak's hosted HTML forms with authorization code + PKCE, the same path the app will use. No admin API, no password grant.
- **51 checks passed:**
  - **Registration and login:**
    - A password shorter than 12 characters is refused.
    - Registration works, and a duplicate email is refused.
    - A wrong password is refused; the right one issues tokens.
  - **Tokens:**
    - Access tokens are RS256, with `aud ∋ evora-api` and a 300 s lifetime.
    - The API rejects a missing token, a tampered token, and an ID token used as an access token.
  - **Endpoints:**
    - Every profile, vehicle, station, journey, route, session and battery endpoint works.
    - Session status rules hold.
    - Batches are atomic, retries are safe, and 501 readings are refused.
  - **Two-user isolation:**
    - Another user's records return `404`.
    - Another user's ids in a request body return `400`.
    - Filters on another user's ids return nothing.
    - Reusing another user's client id returns `409` and leaves their data untouched.
  - **Logout:** it revokes the refresh token.
  - **Database:**
    - Tombstones are kept.
    - A retried upload left no duplicate rows (3 rows, 3 distinct ids).
    - The API log contains no tokens or passwords and no `ERROR` lines.

## 6. Security review

| Area | Finding |
|---|---|
| Authentication | Every `/api/v1/**` route except health needs a valid access token. 11 kinds of bad token are rejected in tests (expired, wrong issuer, wrong audience, ID token, foreign key, `alg: none`, …), and the live run confirmed this with real tokens |
| Authorization / IDOR | Every user-owned read and write is scoped by the token's `sub`, never by a client-supplied user id. Another user's record returns `404`. Another user's id in a body returns `400`. Filters on another user's ids return empty. Composite foreign keys enforce the same rule in the database |
| Input validation | Bean Validation matches column precision and ranges; business rules return field-level `400`s. Malformed JSON, wrong types, bad dates and bad enums return clean `400`s |
| SQL injection | Only derived queries and parameterised JPQL. The one native query (profile insert) uses bound parameters |
| Passwords and tokens | Handled by Keycloak. Neither the database nor the API logs hold passwords or tokens |
| Error leakage | Problem-details bodies have no stack traces, exception text or SQL. A database conflict gives a fixed `409` text; unexpected failures give a fixed `500` text (tested) |
| CORS | Off unless exact origins are configured; native apps don't need it |
| Soft delete | Tombstones are excluded from every read; deleting twice returns `404` |
| Batch limits / transactions | 500 readings per request; one transaction per request (atomicity tested, and confirmed live) |
| Database access | One application login (`evora_app`) owns the schema; separate migration and runtime roles are planned for Phase 6 |

**Remaining risks** (none critical):
1. **Global VIN uniqueness.** Registering a VIN that another account already uses returns `409`, which reveals that the VIN is registered somewhere. Fixing it means deciding whether VINs should be unique per user, which needs a migration.
2. **Existence through id reuse.** A client-chosen UUID that collides with another user's record returns `409`. This is only a theoretical risk, because random UUIDs can't be guessed.
3. **No API rate limiting or request-size cap.** Keycloak protects login against brute force, but the API itself has no limits. Both belong at the production proxy (Phase 6).
4. **Tokens survive sign-out briefly.** An access token stays valid for up to 5 minutes after sign-out. This is by design (stateless API, short lifetime).
5. **Keycloak runs in `start-dev` over HTTP.** Fine locally, but production needs a real setup (§8).
6. **Unlisted specs are still accepted.** A vehicle can reference a battery spec that isn't marked verified. Operators control that table, so the impact is low.
7. **Frontend advisories.** Three moderate npm advisories sit in Expo build tooling.
8. **`backend/.env` still holds `SUPABASE_*` values.** No code reads them, but they include the old project's password (see O2).

## 7. Supabase leftovers (classified)

| Reference | Class |
|---|---|
| `backend/.env`: `SUPABASE_DATABASE_URL`, `_USERNAME`, `_PASSWORD`, `SUPABASE_PROJECT_URL`, `SUPABASE_JWKS_URL`, `SUPABASE_FLYWAY_ENABLED` | **Unused configuration.** No code or config reads them (checked with `git grep`). The file is gitignored |
| `README.md`, `backend/README.md`, `docs/TECH_STACK.md`, `docs/DEVELOPMENT_ROADMAP.md`, `backend/docs/DATABASE_DESIGN.md` | **Historical documentation** ("dropped in Phase 3", superseded steps) |
| `backend/docs/PHASE_2_COMPLETION_REPORT.md` | Historical report |
| `backend/docs/archive/supabase/` | **Archived cleanup tooling.** Not executed |
| Live Supabase project and Docker container `angry_newton` | Outside the repository; untouched |

No active application dependency on Supabase remains.

## 8. Production requirements (deferred; not a Phase 3 deliverable)

Production hosting is **not decided**. Each of these must be settled before any deployment:
- **Backend hosting:** where the Spring Boot API runs, plus TLS termination and a request-size limit at the proxy.
- **PostgreSQL hosting:**
  - Self-hosted or managed PostgreSQL 17.
  - Separate migration and runtime roles.
  - Network isolation.
- **Authentication hosting:**
  - A production-mode Keycloak (`start` with HTTPS and a hostname) and its own database.
  - An SMTP server for email verification and password reset, which are off locally.
- **Backups and disaster recovery:** database and Keycloak backups, point-in-time recovery, and recovery targets for data loss and downtime.
- **Monitoring and logging:** health and metrics scraping, centralised logs, alerting, and log retention.
- **Secrets management:** replace `.env` with a secret store, and set a rotation policy.
- **Scaling:** stateless API instances, a connection-pool budget, and partitioning `battery_consumption_records` by time if volume requires it.
- **Deployment pipeline:** build and publish the image, run migrations, provide rollback.

## 9. Decisions needed

**D1 — Battery-spec catalog data (roadmap: Phase 3 Step 3).**
- The catalog is empty, and every vehicle needs a spec, so in a real environment no one can create a vehicle, journey, session or reading.
- Specifications must not be invented.
- Options:
  - (a) The owner supplies curated, source-attributed specifications, and they ship as migration `V6`.
  - (b) Formally move Step 3 out of Phase 3 and accept that Phase 3 ends with an empty catalog.

**D2 — Account deletion (roadmap: Phase 3).** The database is ready for it:
- Deleting a `user_profiles` row cascades through vehicles, journeys, routes, sessions and readings.
- Shared station and spec catalogs are untouched.
- Removing everything also removes the sync tombstones; the user's other devices then get `401`/`404`.

Not yet decided:
1. **How the identity is removed.**
   - (a) `DELETE /api/v1/me` erases the EVORA data, and the user deletes the Keycloak identity themselves through Keycloak's built-in delete-account action.
   - (b) The API also deletes the Keycloak user through the admin API. This needs a confidential service client and a managed secret.
   - (c) Keycloak deletion triggers EVORA cleanup through an event listener (a custom Keycloak provider).
2. **When data is deleted:** immediately, or after a grace period.
3. **Retention:** does any legal, operational or audit requirement apply? None is documented.

**Lower-priority decisions:**
- **VIN uniqueness:** per user or global (risk 1).
- **Frontend tests:** whether a frontend test suite is a Phase 4 entry requirement.

## 10. Owner actions (not performed by the agent)

- **O1:** Start the API once with the `dev` profile (`.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"`) to apply `V2`–`V5` to `evora-postgres-dev`.
- **O2:** Remove the six unused `SUPABASE_*` lines from `backend/.env`, and rotate the former Supabase database password.
- **O3:** Decide what happens to the live Supabase project and the `angry_newton` container. The archived script is in `backend/docs/archive/supabase/`.

## 11. Outstanding items

- **Phase 3 blockers:**
  - D1 (battery-spec data, or re-scoping it).
  - D2 (account deletion decisions, then implementation).
- **Approved deferred items:** production hosting (§8).
- **Phase 4 work:**
  - Mobile ↔ API integration: Keycloak sign-in with PKCE, SQLite, the sync protocol (including downloading tombstones), and conflict resolution.
  - A frontend test suite.
- **Phase 6 hardening:**
  - Separate database roles.
  - Rate limiting and request-size limits.
  - Production Keycloak.
- **Future enhancements:**
  - Station feed import.
  - Paging cursors for very large reading histories.
  - Resolving the Expo advisories when Expo is upgraded.
