# EVORA Phase 5: Security Report

| | |
|---|---|
| Scope | Backend changes on `feature/phase5-backend` (M1–M5 code, E2E harness, M6 proposal) and the F5-02 frontend fix on `fix/f5-02-logout-token-in-url` |
| Prepared by | Karteya. Reviewer: Krishna |
| Date | 2026-12-09 |
| Method | code inspection of every new query and endpoint; integration tests on Testcontainers; live E2E against throwaway Keycloak 26.8.2 + PostgreSQL 17 + the built jar; a secret scan of the Phase 5 diff |

Status labels: **VERIFIED** (executed evidence) · **INSPECTED** (code review only) · **OPEN**.

## 1. Results by control

| # | Control | Status | Evidence |
|---|---|---|---|
| 1 | **Authentication on new user endpoints.** `/battery-insights`, `/battery-insights/history`, `/journey-estimates` and `/charging-sessions/summary` fall under `anyRequest().authenticated()`; no token gives 401 with `WWW-Authenticate: Bearer` | VERIFIED | `insightsAreOwnerScoped`, `estimatesAreOwnerScoped`, `summaryIsOwnerScopedAndValidated`; E2E `82_` |
| 2 | **Public route is intentional and bounded.** `/stations/nearby` falls under the existing public-catalogue matcher (one child segment of `/api/v1/stations`). It is anonymous, ignores `Authorization`, is cached for 60 s, rate-limited per IP (60/min, burst 20), has a radius ≤ 100 km and a limit ≤ 200. The route is matched by the existing `/api/v1/stations/{stationId}` pattern. Stale "four public routes" wording in the code comments and the OpenAPI description was corrected in M8 (no behaviour change) | VERIFIED | `nearbyIsPublicLikeTheRestOfTheCatalog`, `PublicCatalogRoutesTest`, `invalidSearchesAreRejected…`; E2E anonymous check |
| 3 | **Owner isolation.** Every new query filters on `user_id = :userId` from the JWT `sub`, and vehicles are resolved with `findByIdAndUserIdAndDeletedAtIsNull`. Another user's, unknown or deleted vehicles return the same 404 (reads) or 400 `vehicleId` (body references) | VERIFIED | M2 `insightsAreOwnerScoped`, `aDeletedVehicleHasNoInsights`; M3 `estimatesAreOwnerScoped`; M5 summary isolation; E2E cross-user checks (insights, history, estimate, summary) |
| 4 | **No information leak via the new 409.** `activeSessionId` comes from an owner-scoped query, so it can only name the caller's own session | INSPECTED + VERIFIED | `checkSingleActive` queries by `user.id()`; tests use a single owner |
| 5 | **SQL injection.** All values are bound (`NamedParameterJdbcTemplate` / JPA). The concatenated SQL fragments are compile-time constants, or chosen by a null check (`scope(vehicleId)`). The `date_trunc` unit comes from an enum and is bound. The time zone is bound **and** re-checked against `ZoneId.getAvailableZoneIds()` | INSPECTED | `BatteryInsightQueries`, `StationNearbyQueries`, `ChargingSessionSummaryQueries` |
| 6 | **Input validation.** Bean Validation on bodies; ranges on coordinates, SoC, distances, radius, limits and windows (≤ 366 days); a road distance shorter than the straight line is rejected; malformed UUIDs and enums give 400 | VERIFIED | `invalidQueriesAreRejected`, `invalidInputsAreRejected`, `invalidSearchesAreRejected…`, `chargingNeverLowersTheStateOfCharge` |
| 7 | **Resource limits.** Aggregates run in PostgreSQL over indexed ranges, so no unbounded result sets are loaded. History returns ≤ 367 buckets; nearby ≤ 200 stations; the existing 1 MiB body limit is unchanged | INSPECTED + VERIFIED | `RequestSizeLimitIntegrationTest` (unchanged); limit tests |
| 8 | **Concurrency integrity.** The one-active-session rule holds under parallel requests: 4 simultaneous starts give exactly one 201, three 409s and one row `IN_PROGRESS` | VERIFIED | `concurrentStartsOnOneVehicleLeaveExactlyOneSessionInProgress` (logs `81_`, `86_`) |
| 9 | **No secrets in the repository or reports.** A scan of `216aada..HEAD` for JWTs, private keys, password/secret/API-key assignments and local profile paths finds nothing (the only matches are the intentional README team names). No `.env`, keystore, dump or backup files are committed | VERIFIED | [execution report](PHASE5_EXECUTION_REPORT.md) M7, "Secret and path scan" |
| 10 | **No secrets in runtime logs.** The API log has 0 lines mentioning Bearer/password and 0 ERROR lines. The DB has 0 password-like columns (the 4 `create_payload_hash` SHA-256 idempotency fingerprints are listed separately) | VERIFIED | E2E logs `32_`, `43_`, `52_`, `62_`, `82_`, `87_` |
| 11 | **No new dependencies or external services.** `pom.xml` and `package.json` are unchanged on `feature/phase5-backend`. No routing, traffic, map, station-data or push service is called | VERIFIED | `git diff 216aada..HEAD -- backend/pom.xml frontend/package.json` is empty |
| 12 | **Migration safety.** Nothing applied. V9 is only a proposal outside the Flyway path, tested on a disposable container | VERIFIED | [DB migration report](PHASE5_DB_MIGRATION_REPORT.md); log `70_` |
| 13 | **F5-02: ID token in logout URL logs.** The frontend now POSTs `id_token_hint` in a form body. Keycloak accepts it and ends the session | VERIFIED (code, Jest 27/27, live Keycloak) / **OPEN**: Android logcat re-check (Krishna) | `fe7e494`; logs `20_`–`22_`, `13_` |
| 14 | **OpenAPI exposure.** `/v3/api-docs` is enabled only in the `dev` profile and still requires a token | VERIFIED | `ApiSecurityIntegrationTest` (unchanged); E2E `openapi` check uses a token |

## 2. Residual risks and recommendations

| # | Risk | Severity | Recommendation | Owner |
|---|---|---|---|---|
| R1 | Authenticated endpoints have no per-user rate limit (pre-existing; not introduced by Phase 5) | Low | Consider a per-user token bucket like the public-catalogue filter before production | Karteya (Phase 6 candidate) |
| R2 | The one-active-session rule is enforced in the service. A direct database write outside the API could bypass it | Low | Optional partial unique index in a future reviewed migration (contract §6.5) | Krishna to decide |
| R3 | The public nearby search makes catalogue scraping slightly easier (circle versus box) | Low | Bounded by radius, limit, cache and rate limit, the same exposure class as the existing box search | — |
| R4 | F5-02 is not yet re-verified on Android | Medium until verified | Android sign-out with a logcat scan showing 0 JWTs | Krishna |
| R5 | Frontend honesty findings P5-N01 (placeholder route numbers) and P5-N02 (invented "Kerala" location) | Medium (integrity, not confidentiality) | Fix per the frontend guide | Krishna |

## 3. Not changed by Phase 5 (still as verified in Phase 4)

- JWT validation (issuer, signature through Keycloak JWKS, audience rules).
- The deleted-account guard (403).
- CORS configuration.
- The 1 MiB request limit.
- Public-catalogue isolation from bearer tokens.
- The account-deletion cascade, extended to `reminders` only if V9 is approved; that cascade is verified on a disposable DB.
