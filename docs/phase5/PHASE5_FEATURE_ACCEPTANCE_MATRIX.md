# EVORA Phase 5: Feature Acceptance Matrix

A criterion is **VERIFIED** only with executed evidence (log or commit). Other values:
- **PARTIAL**: one side verified;
- **PENDING**: not yet executed;
- **N/A**.

Evidence logs are in `C:\EVORA_EVIDENCE\phase5_20261209\`.

## M1: Vehicle Management

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | Vehicle CRUD works | VERIFIED | PARTIAL: create, set default and delete exist (Phase 4); detail, edit, archive and restore pending (Krishna) | `VehicleApiIntegrationTest` 14/14; E2E log `13_` (create, get, list, patch, delete) |
| 2 | Archive/restore and default rules | VERIFIED | PENDING | tests `archivingClearsTheDefault…`, `listCanBeFilteredByStatus…`; E2E `13_` |
| 3 | Users access only their own vehicles | VERIFIED | VERIFIED (Phase 4 Android, users A/B) | `otherUsersCannotReadChangeOrDeleteAVehicle`; E2E cross-user checks (GET, PATCH, DELETE, list, feed, create with a foreign id); Phase 4 log `96_` |
| 4 | Data persists locally | N/A | VERIFIED (Phase 4) / PENDING for the new screens | Phase 4 logs `91_`, `94_` |
| 5 | Offline-created vehicles survive force-stop and cold restart | N/A | VERIFIED (Phase 4) / PENDING re-run after the M1 frontend changes | Phase 4 log `94_` |
| 6 | Vehicles sync when connectivity returns | VERIFIED (idempotent create, feed) | VERIFIED (Phase 4) / PENDING re-run | Phase 4 log `95_`; E2E `13_` |
| 7 | No duplicate vehicle records | VERIFIED: replay → 200 `Idempotent-Replay`, 1 row; concurrent duplicate ids serialize | VERIFIED (Phase 4: 1 row, 1 distinct id after repeated syncs) | `concurrentDuplicateClientIdCreatesSerializeCleanly`; E2E `13_`; Phase 4 `95_` |
| 8 | Optimistic concurrency (stale version → 409 with record) | VERIFIED | PENDING (conflict UI flow) | `exactlyOneDefaultVehicleIsMaintained`; E2E `13_` |
| 9 | Backend tests pass | VERIFIED: 176/0/0/0 | — | log `10_` |
| 10 | Frontend tests pass | — | PENDING for M1 screens. Baseline plus F5-02: typecheck 0, lint 0, Jest 27/27 | logs `20_`–`22_` |

**M1 overall: AWAITING REVIEW.** Backend accepted on evidence; frontend items 1, 2 and 4–6 and 8–10 are pending Krishna.

## M2: Battery Health and Energy Insights

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | Summary: latest SoC, SoH, reading mix, SoC min/max/avg, efficiency | VERIFIED | PENDING (no insights screen yet) | `BatteryInsightApiIntegrationTest`: `telemetryOnlyEfficiency…`, `stateOfHealthComesFrom…` |
| 2 | Every figure labelled MEASURED / USER_ENTERED / ESTIMATED / CATALOGUE; weakest contributor wins | VERIFIED | PENDING (badges) | `theWeakestContributorDecidesTheEfficiencyProvenance` |
| 3 | SoH never estimated (null when not reported) | VERIFIED | PENDING | `withoutReadingsOnlyTheCatalogueSpecIsReported`, `stateOfHealthComesFrom…` |
| 4 | Efficiency withheld when unsupported (no data, < 1 km) | VERIFIED | PENDING | `efficiencyIsWithheldBelowOneKilometre`, `withoutReadings…` |
| 5 | History by DAY/WEEK/MONTH in the profile time zone | VERIFIED | PENDING (chart) | `historyBucketsFollowTheProfileTimeZone` (Asia/Kolkata and America/New_York) |
| 6 | Window `[from, to)`, default 30 days, max 366 days | VERIFIED | PENDING | `theWindowIsHalfOpenAndDefaultsToThirtyDays`, `invalidQueriesAreRejected` |
| 7 | Owner isolation (other user, unknown id, deleted vehicle → 404; no token → 401) | VERIFIED | PENDING | `insightsAreOwnerScoped`, `aDeletedVehicleHasNoInsights` |
| 8 | No migration, no new dependency, no paid service | VERIFIED (read-only SQL on V5 table; `pom.xml` unchanged) | N/A | commit diff |
| 9 | Backend tests pass; live stack | VERIFIED: `BatteryInsightApiIntegrationTest` 10/10; full regression 186/0/0/0; live E2E 89/89 (8 M2 checks, including cross-user and deleted vehicle → 404) | — | logs `30_`, `31_`, `32_` |
| 10 | Offline: cached insights with "as of", refresh after outbox drains | N/A | PENDING | — |

**M2 overall: AWAITING REVIEW.** Backend items are verified by tests; the frontend items are pending Krishna.

## M3–M6

Rows are added when each module's contract is published.
