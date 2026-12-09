# EVORA Phase 5: Test Evidence

| | |
|---|---|
| Branch | `feature/phase5-backend` (PR #15); F5-02 on `fix/f5-02-logout-token-in-url` (PR #16) |
| Evidence folder | `C:\EVORA_EVIDENCE\phase5_20261209\` (local; logs are not committed because they contain container IDs and local paths) |
| Rule applied | A result is reported only if the run was executed and its log or exit code was inspected. A log that does not show a count is labelled so below |

## 1. Environments

| Layer | What ran |
|---|---|
| Backend tests | `mvnw -B clean verify`, Java 25, Spring Boot 4.2. Integration tests on **Testcontainers PostgreSQL 17** with Flyway V1–V8 |
| Live E2E | `backend/e2e/Run-Phase3E2E.ps1`: **throwaway** containers (PostgreSQL 17 on 55433, Keycloak 26.8.2 on 8092) and the built jar on 18081 in the `dev` profile. Real browser-style Keycloak flows (hosted registration form, code + PKCE, logout). All containers are removed at the end (`CLEANED_UP`) |
| Frontend gates | Node 22: `npm run typecheck`, `npm run lint`, Jest |
| Migration test | `docs/phase5/migrations/Test-V9-OnDisposableDb.ps1`: a throwaway PostgreSQL 17.11 container. **No shared or developer database is touched** |

## 2. Final results (head of PR #15)

| Gate | Result | Log |
|---|---|---|
| Backend full regression | **206 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (136 main + 36 test sources) | `86_m8_final_backend_regression.log` |
| Live E2E, main client | **102/102 PASS** | `87_m8_final_e2e_harness.log` |
| Live E2E, account-deletion client | **20/20 PASS** | `87_` |
| API log: lines with Bearer/password · ERROR lines | **0 · 0** | `87_` |
| Database after E2E: Flyway versions | V1–V8, all `success=true` (**no V9**) | `87_` |
| OpenAPI document lists every Phase 5 endpoint; snapshot exported | PASS (`missing=[]`); snapshot with 24 paths, scanned: no credentials, no local paths | `87_`; [`openapi/evora-api.phase5.json`](openapi/evora-api.phase5.json) |
| Frontend typecheck · lint · Jest (this branch) | exit 0 · exit 0 · **6 suites, 24/24** | `83_`, `84_`, `85_` |
| V9 proposal on a disposable DB | **32 checks, 0 failures** (V9 **not** applied anywhere else) | `70_` |

### 2.1 Backend tests by class (final run)

| Class | Tests | Failures | Errors | Skipped |
|---|---|---|---|---|
| `EvoraBackendApplicationTests` | 1 | 0 | 0 | 0 |
| `api.AccountDeletionApiIntegrationTest` | 7 | 0 | 0 | 0 |
| `api.ApiErrorHandlingIntegrationTest` | 4 | 0 | 0 | 0 |
| `api.ApiSecurityIntegrationTest` | 18 | 0 | 0 | 0 |
| `api.BatteryInsightApiIntegrationTest` | 10 | 0 | 0 | 0 |
| `api.BatteryRecordApiIntegrationTest` | 12 | 0 | 0 | 0 |
| `api.BatterySpecCatalogApiIntegrationTest` | 6 | 0 | 0 | 0 |
| `api.ChargingSessionApiIntegrationTest` | 18 | 0 | 0 | 0 |
| `api.ChargingSessionLifecycleApiIntegrationTest` | 7 | 0 | 0 | 0 |
| `api.CorsConfiguredIntegrationTest` | 2 | 0 | 0 | 0 |
| `api.JourneyApiIntegrationTest` | 12 | 0 | 0 | 0 |
| `api.JourneyEstimateApiIntegrationTest` | 7 | 0 | 0 | 0 |
| `api.ProfileApiIntegrationTest` | 4 | 0 | 0 | 0 |
| `api.PublicCatalogRateLimitIntegrationTest` | 2 | 0 | 0 | 0 |
| `api.RequestSizeLimitIntegrationTest` | 2 | 0 | 0 | 0 |
| `api.StationApiIntegrationTest` | 14 | 0 | 0 | 0 |
| `api.StationNearbyApiIntegrationTest` | 6 | 0 | 0 | 0 |
| `api.SyncChangesApiIntegrationTest` | 3 | 0 | 0 | 0 |
| `api.VehicleApiIntegrationTest` | 14 | 0 | 0 | 0 |
| `config.PublicCatalogRateLimitFilterTest` | 2 | 0 | 0 | 0 |
| `config.RequestSizeLimitFilterTest` | 3 | 0 | 0 | 0 |
| `controller.HealthControllerTest` | 1 | 0 | 0 | 0 |
| `database.CatalogAndUpgradeMigrationIntegrationTest` | 9 | 0 | 0 | 0 |
| `database.MigrationIntegrationTest` | 7 | 0 | 0 | 0 |
| `database.ReferentialIntegrityIntegrationTest` | 13 | 0 | 0 | 0 |
| `database.SyncSequenceConcurrencyIntegrationTest` | 5 | 0 | 0 | 0 |
| `repository.RepositoryIntegrationTest` | 6 | 0 | 0 | 0 |
| `security.OidcJwtDecodersTest` | 6 | 0 | 0 | 0 |
| `security.PublicCatalogRoutesTest` | 1 | 0 | 0 | 0 |
| `service.HealthServiceTest` | 1 | 0 | 0 | 0 |
| `service.WaypointValidatorTest` | 3 | 0 | 0 | 0 |
| **Total (31 classes)** | **206** | **0** | **0** | **0** |

## 3. Progression per milestone

Every full regression and E2E run since M1. Each row was executed on that milestone's commit or working tree. The compiled-source count in each log matches that milestone's snapshot.

| Milestone | Backend regression (tests / failures / errors / skipped) | Live E2E main | Deletion client | Logs |
|---|---|---|---|---|
| M1 + F5-01/F5-02 harness | 176 / 0 / 0 / 0 | 78/78, then 81/81 with the F5-02 logout checks | 20/20 | `10_`, `11_`–`13_` |
| M2 | 186 / 0 / 0 / 0 | 89/89 | 20/20 | `31_`, `32_` |
| M3 | 193 / 0 / 0 / 0 | 93/93 | 20/20 | `42_`, `43_` |
| M4 | 199 / 0 / 0 / 0 | 95/95 | 20/20 | `51_`, `52_` |
| M5 | 205 / 0 / 0 / 0 | 101/101 | 20/20 | `61_`, `62_` |
| M7 (concurrency test, `openapi` check) | 206 / 0 / 0 / 0 | 102/102 | 20/20 | `81_`, `82_` |
| M8 final (wording fix in the public-route description) | 206 / 0 / 0 / 0 | 102/102 | 20/20 | `86_`, `87_` |

### 3.1 New Phase 5 test classes

| Class | Tests | What it proves |
|---|---|---|
| `VehicleApiIntegrationTest` (extended in M1) | 14 | status filter; archiving clears the default; an archived vehicle cannot be the default |
| `BatteryInsightApiIntegrationTest` (M2) | 10 | provenance labels (the weakest contributor wins); efficiency only above 1 km; SoH only from readings; history buckets in the caller's time zone; owner isolation; deleted vehicle → 404; validation |
| `JourneyEstimateApiIntegrationTest` (M3) | 7 | straight line × 1.30 when no road distance is given; energy = km × Wh/km; observed efficiency only when MEASURED, ≥ 50 km, ≤ 90 days; `NO_EFFICIENCY_DATA`; a road distance shorter than the straight line → 400; another user's vehicle → 400 `vehicleId` |
| `StationNearbyApiIntegrationTest` (M4) | 6 | distance ordering with a stable tie-break; radius and limit bounds; public route that ignores tokens; validation |
| `ChargingSessionLifecycleApiIntegrationTest` (M5, M7) | 7 | one `IN_PROGRESS` session per vehicle on create, status change and vehicle change (409 `active-session-conflict` with `activeSessionId`); `endSocPct` ≥ `startSocPct`; summary totals and provenance; owner isolation; **4 parallel starts → exactly one 201, three 409, one row `IN_PROGRESS`** |
| `PublicCatalogRoutesTest` (extended in M4) | 1 | `/api/v1/stations/nearby` is public; deeper paths are not |

### 3.2 Live E2E checks added in Phase 5

| Block | Checks |
|---|---|
| `vehicles` | status filter; archive clears the default; archived vehicle cannot be the default |
| `stations` | anonymous nearby search with a measured distance; radius limit → 400 |
| `session-rules` | second active session → 409 with `activeSessionId`; SoC rule → 400; summary totals; another user's vehicle in the summary filter → 404 |
| `insights` | provenance labels; history; `from` after `to` → 400; cross-user → 404; no token → 401; deleted vehicle → 404 (in `vehicle-delete`) |
| `estimates` | with and without a road distance; shorter-than-straight-line → 400; another user's vehicle → 400 |
| `openapi` | the token-protected `/v3/api-docs` lists every Phase 5 path; optional snapshot export |
| logout (F5-02) | the form-POST RP-initiated logout with `id_token_hint` in the body redirects to the app and ends the session |

## 4. Notes on the evidence (read before relying on it)

1. **Targeted runs.** Logs `30_`, `41_`, `50_`, `60_` and `80_` were single-class runs with `mvnw -q`. Quiet mode prints no summary, so those logs show no counts. Their result was taken from the exit code at the time. **The per-class counts quoted in the reports are confirmed by the full-regression logs** (`31_`, `42_`, `51_`, `61_`, `81_`, `86_`), which list each class.
2. **One recorded failure.** `40_` (first M3 run) has 1 failure. The test used a 100 km road distance for a 136 km straight line, and the API correctly rejected it. The test data was fixed (150 km); the API was not changed.
3. **Jest counts differ by branch.** This branch has 24 tests. The F5-02 branch has 27, because its fix adds the regression tests (`22_`). Both are correct for their branch.
4. **The OpenAPI snapshot** was generated by the harness from the throwaway stack. Its `servers` entry is that stack's `http://localhost:18081`; replace it with your target when generating client types. It contains no credentials.
5. **Not tested here, and not claimed:** Android emulator runs of the Phase 5 screens (the frontend is Krishna's), the F5-02 Android logcat re-check, and iOS native verification (F5-06, which needs macOS).
