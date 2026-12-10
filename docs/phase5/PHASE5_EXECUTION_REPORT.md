# EVORA Phase 5: Execution Report

| | |
|---|---|
| Authorization | Krishna's *Phase 5 Master Implementation and Completion* approval (backend: Karteya; frontend: Krishna; approver: Krishna) |
| Baseline | `main` @ `216aada` (code), Flyway V8 |
| Evidence folder | `C:\EVORA_EVIDENCE\phase5_20261209\` (log numbers below refer to it) |
| Report status | **Final for this delivery (M8, 2026-12-09).** The M6 entry is updated again only if V9 and `expo-notifications` are approved |

Labels: **COMPLETED** · **IN PROGRESS** · **BLOCKED** · **AWAITING REVIEW** · **NOT STARTED**.

## Milestone status

| Milestone | Status | Summary |
|---|---|---|
| M0 Baseline and follow-up tracking | **COMPLETED** | §1–§3 below; [follow-up tracker](PHASE5_FOLLOWUP_TRACKER.md) |
| M1 Vehicle Management | **AWAITING REVIEW**: backend done; frontend with Krishna | contract and frontend guide published; backend additions and tests green; no migration needed |
| M2 Battery health and energy insights | **AWAITING REVIEW**: backend done; frontend with Krishna | read-only insights and history endpoints with provenance labels; no migration; tests and live E2E green |
| M3 Journey planning | **AWAITING REVIEW**: backend done; frontend with Krishna | deterministic, labelled energy-estimate endpoint; frontend finding P5-N01 (placeholder route numbers); no migration |
| M4 Charging station discovery | **AWAITING REVIEW**: backend done; frontend and data-source decision with Krishna | radius search; availability honesty rules; findings P5-N02 and P5-N03; no migration |
| M5 Charging session management | **AWAITING REVIEW**: backend done; frontend with Krishna | one session in progress per vehicle; SoC rule; summary endpoint; no migration |
| M6 Notifications and reminders | **BLOCKED (proposal ready)** | V9 proposal tested on a disposable DB (32/32), **not applied**; awaiting Krishna's approval of V9 and of `expo-notifications` |
| M7 Full integration and reliability | **COMPLETED** (backend side) | concurrency test for the one-active-session rule; OpenAPI check and snapshot; full regression, live E2E and frontend gates green; security review and secret scan clean |
| M8 Final acceptance | **AWAITING REVIEW** | the 8 deliverables are in `docs/phase5/`; acceptance now depends on Krishna's frontend work, Android checks and decisions ([acceptance checklist](PHASE5_ACCEPTANCE_CHECKLIST.md)) |

---

## 1. M0: Baseline verification (2026-12-09)

| Check | Result |
|---|---|
| Authorized baseline | `main` = `216aada` locally |
| Remote `origin/main` | **`64e9371`**: `216aada` plus PR #14 (README team banner, docs only). `216aada` is an ancestor; `backend/` and `frontend/` are **identical** to `216aada` (`git diff --quiet 216aada origin/main -- backend frontend`). **Non-blocking difference, recorded here.** Local `main` was fast-forwarded to `64e9371` (no rewrite) |
| Working tree | clean |
| Worktrees | `EVORA` (main), `EVORA-backend-phase3` (`feature/phase4-backend` @ `08540d5`), `EVORA-frontend-phase4` (`feature/phase4-frontend` @ `0949a28`). Untouched |
| Phase 5 branches | `feature/phase5-backend` (backend, from `64e9371`) and `fix/f5-02-logout-token-in-url` (frontend auth fix, from `64e9371`) |
| Flyway (`evora_dev`) | V1–V8 applied, `success=t`; the repository holds V1–V8 only, so **the next free version is V9** |
| PostgreSQL schema `evora` | 14 tables: `battery_consumption_records`, `charging_connectors`, `charging_sessions`, `charging_stations`, `deleted_accounts`, `flyway_schema_history`, `journey_routes`, `journeys`, `sync_change_log`, `user_profiles`, `user_sync_state`, `vehicle_battery_spec_sources`, `vehicle_battery_specs`, `vehicles` |
| Keycloak | dev container 26.8.2, realm `evora` (committed `backend/keycloak/evora-realm.json`). Public client `evora-mobile`, PKCE, redirect `evora://oauth/callback` and `exp://*`, self-registration on |
| SQLite (app) | schema `user_version` 1, 12 tables: `cached_battery_specs`, `cached_stations`, `local_user_profiles`, `local_vehicles`, `local_journeys`, `local_journey_routes`, `local_charging_sessions`, `local_battery_records`, `journey_drafts`, `sync_outbox`, `sync_meta`, `sync_conflicts` |
| CI | `.github/workflows/ci.yml` runs on push and PR: Backend (Java 25, `./mvnw clean verify` with PostgreSQL 17 Testcontainers) and Frontend (Node 22: `npm ci`, typecheck, `npm audit --omit=dev --audit-level=high`). Last run on `216aada`: success |
| OpenAPI | springdoc, `/v3/api-docs` (token required since Phase 4) |
| Roadmap difference | `docs/DEVELOPMENT_ROADMAP.md` describes Phase 5 as "Battery Intelligence, Telemetry & Agentic Recommendations". **This authorization's six modules are the governing scope.** Updating the roadmap is left to Krishna (see M8) |

## 2. Repository structure (inspected, not assumed)

### Backend (`backend/`)

Spring Boot 4.2, Java 25.

| Area | Contents |
|---|---|
| Controllers (9) | `Health`, `BatterySpec` (public), `Station` (public), `Profile` (`/me`), `Vehicle`, `Journey` (and routes), `ChargingSession`, `BatteryRecord`, `Sync` |
| Endpoints | 32; inventory in the [API contracts §2](PHASE5_API_CONTRACTS.md) |
| Conventions | RFC 9457 Problem Details; `expectedSyncVersion` optimistic concurrency on `PATCH`/`DELETE`; client-id idempotent creates; soft-delete tombstones; per-user `change_seq` feed (V8) |
| Tests | 28 test classes plus 4 support classes. **Phase 4 baseline: 174 tests** (log `42_` of Phase 4) |
| Live harness | `backend/e2e` |

### Frontend (`frontend/`)

Expo SDK 58, React Native 0.88, TypeScript.

| Area | Contents |
|---|---|
| Routes | tabs Home, Planner, Stations, Vehicle, Settings; `journey/[id]`, `station/[id]`, `oauth/callback` |
| Infrastructure | `authManager` (PKCE, secure storage, single-flight refresh), expo-sqlite store with repositories, outbox and `syncEngine` (create/patch/delete for every user entity), `SyncProvider`, zustand `uiStore`, zod API schemas |
| Libraries | TanStack Query is installed |
| Tests | Jest, 6 suites, 24 tests at baseline |

### Modules already present from Phases 3–4

Vehicle, battery record, journey/route, station and charging-session APIs, with frontend offline flows. **Not present: notifications and reminders** (M6, new).

## 3. Risk register

| ID | Risk | Likelihood / impact | Mitigation | Owner |
|---|---|---|---|---|
| R1 | Frontend and backend drift on contracts | M / H | one authoritative contract doc per module, published before implementation; the live harness exercises the real API | Karteya and Krishna |
| R2 | Migration applied without review | L / H | proposals only. Disposable-DB test evidence before review; nothing is applied to `evora_dev` until Krishna authorizes | Karteya |
| R3 | No free, trustworthy live station availability source | H / M | label all station data as static (source plus `lastStatusSyncedAt`); no scraping and no paid feeds | Karteya |
| R4 | Routing and energy estimates mistaken for measurements | M / H | every estimate carries a source or confidence label (`routeSource`, `confidenceLevel`, `dataSource`) | Karteya and Krishna |
| R5 | Remote push needs a paid or unapproved service | H / M | M6 uses local notifications on the device; the backend stores preferences and reminders only. `expo-notifications` needs dependency approval | Krishna |
| R6 | Windows MAX_PATH blocks local Android builds | H / M | short-root export plus `buildStagingDirectory` workaround (Phase 4); document it in `frontend/docs` | Krishna |
| R7 | iOS remains unverified | H / M | F5-06 checklist; never claimed without evidence | Karteya and Krishna |
| R8 | Token or PII leakage in logs | L / H | F5-02 fix; harness checks API logs for bearer tokens; VIN never logged | Karteya |
| R9 | Parallel work overwrites another developer's changes | L / H | separate branches, PR-only merges, no force-push | both |

## 4. Milestone log

### M1: Vehicle Management

**Status: AWAITING REVIEW.** Backend COMPLETED; frontend with Krishna.

| Item | Result |
|---|---|
| Existing implementation inspected | full CRUD with `PATCH`, soft delete, idempotent create, optimistic concurrency, ownership 404, sync feed. **No duplicate routes added; `PUT` not introduced** |
| Gaps found and fixed (`0707644`) | (1) `GET /api/v1/vehicles?status=ACTIVE\|ARCHIVED`; (2) archiving clears the default; (3) an archived vehicle cannot become the default (400) |
| Migration | **None needed.** The existing index `(user_id, vehicle_status) WHERE deleted_at IS NULL` serves the filter |
| Dependencies | none added |
| Contract | [PHASE5_API_CONTRACTS.md §1](PHASE5_API_CONTRACTS.md), with 3 decisions for Krishna in §1.9 |
| Frontend specification | [PHASE5_FRONTEND_INTEGRATION_GUIDE.md](PHASE5_FRONTEND_INTEGRATION_GUIDE.md) M1 |
| Backend tests | `VehicleApiIntegrationTest` 14/14. **Full regression `mvnw clean verify`: 176 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (log `10_`) |
| Live E2E (throwaway PostgreSQL 17 + Keycloak 26.8.2 + jar) | **81/81 PASS** (log `13_`), including idempotent replay, stale-version 409, archive rules, cross-user isolation (10 checks) and per-user sync feed isolation. Account-deletion client 20/20. 0 API errors, 0 tokens in API logs |
| Frontend work | **with Krishna**: detail, edit, archive/restore, delete confirmation, archived section, validation mapping |
| Android verification | **NOT STARTED** for M1 additions; Krishna, after the frontend work |

### M2: Battery Health and Energy Insights

**Status: AWAITING REVIEW.** Backend COMPLETED; frontend with Krishna.

| Item | Result |
|---|---|
| Existing implementation inspected | battery readings: batch upload, window list, latest, get. Each reading carries `dataSource` (`TELEMETRY_OBD`, `TELEMETRY_OEM`, `MANUAL`, `ESTIMATED`). The catalogue spec has `usableCapacityKwh` and `baselineEfficiencyWhPerKm`. No insight or summary endpoint existed |
| Added | `GET /api/v1/battery-insights` (summary) and `GET /api/v1/battery-insights/history` (DAY/WEEK/MONTH buckets in the profile time zone). Every figure carries a provenance (`MEASURED`, `USER_ENTERED`, `ESTIMATED`, `CATALOGUE`), and the weakest contributor wins. SoH is reported only from readings that carry it. Efficiency is withheld with a reason when there is no data or less than 1 km |
| Implementation | aggregates run in PostgreSQL (`BatteryInsightQueries`, `NamedParameterJdbcTemplate` from the existing JPA starter), so a year of readings is never loaded into memory. The window is `[from, to)`, 30 days by default, 366 days at most |
| Migration | **None.** Read-only over the V5 table; the existing index `(vehicle_id, recorded_at DESC)` serves the window |
| Dependencies | none added (`pom.xml` unchanged) |
| Contract | [PHASE5_API_CONTRACTS.md §3](PHASE5_API_CONTRACTS.md), with 4 decisions for Krishna in §3.7 |
| Frontend specification | [PHASE5_FRONTEND_INTEGRATION_GUIDE.md](PHASE5_FRONTEND_INTEGRATION_GUIDE.md) M2 |
| Backend tests | `BatteryInsightApiIntegrationTest` **10/10** (log `30_`). **Full regression: 186 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (log `31_`) |
| Live E2E | **89/89 PASS** (log `32_`), including 8 new insight checks: provenance, 150.0 Wh/km MEASURED, SoH, history time zone, 400 validation, cross-user 404, no token 401, deleted vehicle 404. Deletion client 20/20; 0 API ERROR lines; 0 Bearer/password log lines |
| Frontend work | **with Krishna**: insights screen, provenance badges, history chart, offline cache |

### M3: Journey Planning

**Status: AWAITING REVIEW.** Backend COMPLETED; frontend with Krishna.

| Item | Result |
|---|---|
| Existing implementation inspected | journeys (CRUD, plan locking while `PLANNED`, a six-state lifecycle with final states, `targetBelowReserveWarning`) and routes (versioning, one selected route, waypoint schema v1, `routeSource` and `confidenceLevel` labels). The server has no estimate logic |
| Finding | **P5-N01:** the frontend's offline journey route uses fixed placeholder numbers (130 km, 210 min, 22.5 kWh) that are synced as estimates. Tracked; the fix belongs to the frontend |
| Added | `POST /api/v1/journey-estimates`: haversine distance (× 1.30 only when no road distance is given, labelled), efficiency from the vehicle's own all-telemetry readings (≥ 50 km in 90 days) or the catalogue, arrival SoC (may be negative), charging need, a lower bound on stops, and driving time at an assumed 50 km/h. Always `ESTIMATED`, with `confidenceLevel` and explicit `limitations` |
| External services | **none.** No routing, traffic, map or availability provider is called |
| Migration and dependencies | none |
| Contract | [PHASE5_API_CONTRACTS.md §4](PHASE5_API_CONTRACTS.md), with 5 decisions for Krishna in §4.4 |
| Backend tests | `JourneyEstimateApiIntegrationTest` **7/7** (log `41_`; the first run's failure, log `40_`, was a test-data error: a road distance shorter than the straight line, correctly rejected by the API). **Full regression: 193 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (log `42_`) |
| Live E2E | **93/93 PASS** (log `43_`), including 4 estimate checks. Deletion client 20/20; 0 API ERROR lines; 0 Bearer/password log lines |
| Design correction during M3 | a foreign `vehicleId` now returns **400 on `vehicleId`** (not 404), matching journeys and sessions, where the vehicle is a body field |

### M4: Charging Station Discovery

**Status: AWAITING REVIEW.** Backend COMPLETED. The frontend and the data-source decision are with Krishna.

| Item | Result |
|---|---|
| Existing implementation inspected | public bounding-box search (2° box, connector and power filters, stable order, truncation flag), detail, per-connector status with `statusSource` and `lastStatusSyncedAt`, `Cache-Control` and the per-IP rate limit. **No seed data, no importer, and no code that writes `LIVE_TELEMETRY`** |
| Findings | **P5-N02:** the frontend shows "Kerala" for missing locations and searches a fixed Kerala box. **P5-N03:** there is no station data source |
| Added | `GET /api/v1/stations/nearby`: radius ≤ 100 km (default 25), nearest first by haversine computed in PostgreSQL after a box pre-filter, `distanceBasis = STRAIGHT_LINE`, the same filters, `limit` ≤ 200 (default 50), truncation flag. It falls under the existing public-catalogue matcher, so it is public, cached and rate-limited |
| Migration and dependencies | none. The existing `idx_charging_stations_geo` index serves the pre-filter |
| Contract | [PHASE5_API_CONTRACTS.md §5](PHASE5_API_CONTRACTS.md), with availability honesty rules and 4 decisions for Krishna |
| Backend tests | `StationNearbyApiIntegrationTest` **6/6**, `StationApiIntegrationTest` 14/14 (log `50_`). **Full regression: 199 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (log `51_`) |
| Live E2E | **95/95 PASS** (log `52_`), including an anonymous nearby search (1.104 km) and the radius limit. Deletion client 20/20; 0 API ERROR lines; 0 Bearer/password log lines |

### M5: Charging Session Management

**Status: AWAITING REVIEW.** Backend COMPLETED; frontend with Krishna.

| Item | Result |
|---|---|
| Existing implementation inspected | sessions with idempotent create, OCC, soft delete, a 5-state lifecycle with final states, automatic `startedAt`/`endedAt`, catalogue location checks. **Gaps:** a vehicle could have several sessions in progress; end SoC could be below start SoC; there were no totals |
| Added | (1) one `IN_PROGRESS` session per vehicle: 409 `active-session-conflict` with `activeSessionId`, checked on create, status change and vehicle change, under the per-user sync lock. (2) `endSocPct` ≥ `startSocPct`. (3) `GET /api/v1/charging-sessions/summary`: counts by status, completed energy and cost with "sessions reporting" counts, weakest provenance, and an average ₹/kWh only from sessions reporting both |
| Migration and dependencies | none. The rule is enforced in the service. A database-level partial unique index would need a reviewed migration; it is offered as an option in contract §6.5 |
| Contract | [PHASE5_API_CONTRACTS.md §6](PHASE5_API_CONTRACTS.md), with 4 decisions for Krishna |
| Backend tests | `ChargingSessionLifecycleApiIntegrationTest` **6/6**; existing `ChargingSessionApiIntegrationTest` 18/18 unchanged (log `60_`). **Full regression: 205 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (log `61_`) |
| Live E2E | **101/101 PASS** (log `62_`), including 6 M5 checks. Deletion client 20/20; 0 API ERROR lines; 0 Bearer/password log lines |

### M6: Notifications and Reminders

**Status: BLOCKED (proposal ready).**

| Item | Result |
|---|---|
| Existing implementation inspected | there are no notification or reminder tables, endpoints or frontend modules; `expo-notifications` is not a dependency |
| Proposal | V9 adds a `reminders` table (offline-first, with composite FKs, CHECKs and feed triggers reusing the V8 functions) and preference columns on `user_profiles`, and widens the feed entity-type CHECK with `REMINDER`. File: `docs/phase5/migrations/V9__…PROPOSED.sql`, **outside the Flyway path** |
| Test | disposable PostgreSQL 17.11: V1–V8, seed data, V9, then **32/32 checks PASS** (log `70_`) |
| Applied | **nowhere** (only throwaway containers) |
| Contract | [PHASE5_API_CONTRACTS.md §7](PHASE5_API_CONTRACTS.md), marked PROPOSED; delivery is local notifications only, with no push service |
| Blockers | (1) Krishna's authorization of V9 ([migration report §3.6](PHASE5_DB_MIGRATION_REPORT.md)); (2) approval of the `expo-notifications` npm dependency |

### M7: Full integration and reliability

**Status: COMPLETED (backend side).**

| Item | Result |
|---|---|
| Concurrency | new test `concurrentStartsOnOneVehicleLeaveExactlyOneSessionInProgress`: 4 parallel starts on one vehicle give exactly one 201, three 409 `active-session-conflict` and one `IN_PROGRESS` row. The per-user sync lock serialises the check and the insert |
| OpenAPI | the E2E harness now fetches the token-protected `/v3/api-docs`, checks that every Phase 5 path is listed and exports a snapshot to [`openapi/evora-api.phase5.json`](openapi/evora-api.phase5.json) (24 paths; scanned: no credentials, no local paths) |
| Integration run (`82_`) | backend **206/0/0/0** (`81_`); live E2E **102/102**; deletion client **20/20**; 0 API ERROR lines; 0 Bearer/password log lines |
| Frontend gates on this branch | typecheck exit 0, lint exit 0, Jest **6 suites, 24/24** (`83_`–`85_`) |
| Security review | [security report](PHASE5_SECURITY_REPORT.md): 14 controls, 5 residual risks, none high |
| Secret and path scan | every file changed since `216aada`, plus untracked files, scanned for JWTs, private keys, password/secret/API-key assignments and local profile paths: **no matches** (the README banner asset's team names are excluded on purpose) |
| Dependencies and migrations | `git diff 216aada -- backend/pom.xml frontend/package.json frontend/package-lock.json` is empty; `db/migration` holds V1–V8 only |

### M8: Final acceptance package

**Status: AWAITING REVIEW.**

| Item | Result |
|---|---|
| Wording fix found in review | code comments and the OpenAPI description still said "four public catalogue GET endpoints". M4's `/api/v1/stations/nearby` is a fifth public route, matched by the existing `/api/v1/stations/{stationId}` pattern (intended, tested). Text corrected in `OpenApiConfig`, `SecurityConfig` and `PublicCatalogRoutes`; **no behaviour change** |
| Final gates after the fix | backend **206/0/0/0**, BUILD SUCCESS (`86_`); live E2E **102/102**, deletion client **20/20**, Flyway V1–V8 only, 0 API ERROR lines, 0 Bearer/password log lines, containers removed (`87_`); OpenAPI snapshot re-exported |
| Deliverables | [execution report](PHASE5_EXECUTION_REPORT.md) (this file) · [API contracts](PHASE5_API_CONTRACTS.md) · [frontend guide](PHASE5_FRONTEND_INTEGRATION_GUIDE.md) · [DB migration report](PHASE5_DB_MIGRATION_REPORT.md) · [test evidence](PHASE5_TEST_EVIDENCE.md) · [security report](PHASE5_SECURITY_REPORT.md) · [follow-up closure](PHASE5_FOLLOWUP_CLOSURE.md) · [acceptance checklist](PHASE5_ACCEPTANCE_CHECKLIST.md); also the [feature acceptance matrix](PHASE5_FEATURE_ACCEPTANCE_MATRIX.md) and the [follow-up tracker](PHASE5_FOLLOWUP_TRACKER.md) |
| Not done, and not claimed | M6 implementation (blocked on approvals); frontend M1–M5 screens (Krishna); Android checks, including the F5-02 logcat re-check (Krishna); iOS (F5-06, needs macOS) |
| Roadmap | `docs/DEVELOPMENT_ROADMAP.md` is **not** edited here; the M0 note stands. Krishna decides whether to replace its Phase 5 description with this authorization's scope |
| Phase 6 | **not started** |

### Follow-ups progressed during M1

| ID | Progress |
|---|---|
| F5-01 | **done**: harness `43a1066` and `3353211`, logs `11_`–`13_` |
| F5-02 | **fix done**: `fe7e494` on `fix/f5-02-logout-token-in-url`; typecheck, lint and Jest 27/27 (logs `20_`–`22_`). Keycloak accepts the POST logout and ends the session (harness, log `13_`). **Android logcat re-check outstanding (Krishna)** |
| F5-03 to F5-05 | inspected; recommendations awaiting Krishna's decision |
| F5-06 | iOS checklist written |

### Commits (Phase 5)

| Commit | Branch | Content |
|---|---|---|
| `0707644` | `feature/phase5-backend` | M1 vehicle status filter and archive/default rules, with tests |
| `43a1066` | `feature/phase5-backend` | F5-01 harness update |
| `3353211` | `feature/phase5-backend` | F5-02 Keycloak POST-logout check in the harness |
| `fe7e494` | `fix/f5-02-logout-token-in-url` | F5-02 frontend fix and Jest regression test |
| (this doc set) | `feature/phase5-backend` | Phase 5 contracts, guide, tracker, matrix, report |
| `ecb7cd3` | `feature/phase5-backend` | M2 battery insights endpoints, tests and E2E checks |
| `ecaa5c1` | `feature/phase5-backend` | M2 contract, frontend guide, matrix, report |
| `a764eef`, `dad51db` | `feature/phase5-backend` | journey estimate endpoint, tests and E2E checks; M3 contract, guide, matrix, P5-N01 |
| `de033fc`, `4231ff1` | `feature/phase5-backend` | nearby station search, tests and E2E checks; M4 contract, guide, matrix, P5-N02, P5-N03 |
| `40153ae`, `77265bc` | `feature/phase5-backend` | session rules and summary, tests and E2E checks; M5 contract, guide, matrix |
| `71865c3` | `feature/phase5-backend` | V9 proposal (not applied), disposable-DB test script, migration report, M6 contract |
| (M7/M8 commit) | `feature/phase5-backend` | concurrency test, harness `openapi` block, public-route wording fix, OpenAPI snapshot, security report, test evidence, follow-up closure, acceptance checklist |

**Next:** Krishna's review of PR #15 and PR #16 and the decisions in the [acceptance checklist](PHASE5_ACCEPTANCE_CHECKLIST.md) §D. M6 implementation starts only after V9 and `expo-notifications` are approved. Phase 6 is not started.
