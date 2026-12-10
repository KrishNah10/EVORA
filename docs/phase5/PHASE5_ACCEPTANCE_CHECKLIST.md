# EVORA Phase 5: Acceptance Checklist (for Krishna)

How to use it. Tick an item only with evidence (a log, a screenshot or a PR link). The per-criterion detail and evidence for the backend are in the [Feature Acceptance Matrix](PHASE5_FEATURE_ACCEPTANCE_MATRIX.md). The backend boxes below are pre-filled where executed evidence exists; every other box is still open.

Legend: ☑ verified with evidence · ☐ open.

## A. Backend (Karteya). Branch `feature/phase5-backend`, PR #15

| # | Item | State | Evidence |
|---|---|---|---|
| A1 | M1 vehicle additions: status filter; archive and default rules | ☑ | `VehicleApiIntegrationTest` 14/14; E2E |
| A2 | M2 battery insights and history with provenance labels | ☑ | `BatteryInsightApiIntegrationTest` 10/10; E2E |
| A3 | M3 journey energy estimates (deterministic, labelled, no external service) | ☑ | `JourneyEstimateApiIntegrationTest` 7/7; E2E |
| A4 | M4 nearby station search (public, bounded) | ☑ | `StationNearbyApiIntegrationTest` 6/6; E2E |
| A5 | M5 one active session per vehicle (including under concurrency); SoC rule; summary | ☑ | `ChargingSessionLifecycleApiIntegrationTest` 7/7; E2E |
| A6 | Full backend regression green on the final commit | ☑ | [test evidence](PHASE5_TEST_EVIDENCE.md) |
| A7 | Live E2E (Keycloak + PostgreSQL + jar) green, including cross-user isolation | ☑ | [test evidence](PHASE5_TEST_EVIDENCE.md) |
| A8 | No migration applied; no new dependency; no external or paid service | ☑ | [DB migration report](PHASE5_DB_MIGRATION_REPORT.md); [security report](PHASE5_SECURITY_REPORT.md) §1.11 |
| A9 | CI green on PR #15 | ☑ on the final head `0e36e68` (run 48260230885: Backend pass, Frontend pass) | GitHub checks |
| A10 | Krishna has reviewed and approved PR #15 | ☐ | — |

## B. Frontend (Krishna)

Each item points to its section of the [Frontend Integration Guide](PHASE5_FRONTEND_INTEGRATION_GUIDE.md).

| # | Item | State |
|---|---|---|
| B1 | M1: vehicle detail, edit, archive/restore, delete confirmation, validation mapping, conflict UI | ☐ |
| B2 | M2: insights screen, provenance badges, history chart, offline cache with "as of" | ☐ |
| B3 | M3: **P5-N01 fixed** (no placeholder route numbers); estimate shown with confidence and limitations; offline estimate equals the server's | ☐ |
| B4 | M4: **P5-N02 fixed** (no invented location); nearby search; "live" only for `LIVE_TELEMETRY` < 5 min | ☐ |
| B5 | M5: second active session prevented locally; 409 `active-session-conflict` mapped; SoC check; real times for logged sessions; summary card | ☐ |
| B6 | Typecheck, lint and Jest green after the changes | ☐ |
| B7 | OpenAPI types regenerated from `docs/phase5/openapi/evora-api.phase5.json` (or from `/v3/api-docs`) | ☐ |

## C. Android verification (Krishna)

| # | Item | State |
|---|---|---|
| C1 | **F5-02:** sign out on the emulator; logcat scan finds 0 JWTs | ☐ |
| C2 | M1–M5 screens on the emulator against the dev stack | ☐ |
| C3 | Offline create, then force-stop and cold restart, then reconnect: exactly one server row per item | ☐ |
| C4 | Two users on one device: no data leaks | ☐ |

## D. Decisions (Krishna)

| # | Decision | State |
|---|---|---|
| D1 | Module decisions: contract §1.9, §3.7, §4.4, §5.5, §6.5 | ☐ |
| D2 | V9 migration: approve, change or reject (migration report §3.6) | ☐ |
| D3 | `expo-notifications` dependency | ☐ |
| D4 | Station data source (P5-N03) | ☐ |
| D5 | Follow-ups F5-03, F5-04, F5-05 ([closure report](PHASE5_FOLLOWUP_CLOSURE.md)) | ☐ |

## E. Out of reach in this environment

| # | Item | State |
|---|---|---|
| E1 | iOS native verification (F5-06), which needs macOS and Xcode | ☐ deferred; never claimed |
| E2 | M6 implementation, which needs D2 and D3 | ☐ blocked |

**Phase 5 is accepted** when A10, all of B, C1–C4 and D1–D5 are ticked, and E2 is either done or explicitly deferred by Krishna.
