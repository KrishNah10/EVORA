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

## M3: Journey Planning

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | Journey and route CRUD, lifecycle transitions, selected route | VERIFIED (Phases 3–4, unchanged) | VERIFIED for create/list (Phase 4); lifecycle actions PENDING | `JourneyApiIntegrationTest`; E2E `43_` journeys block |
| 2 | Energy estimate is deterministic and labelled ESTIMATED, with basis, confidence and limitations | VERIFIED | PENDING | `JourneyEstimateApiIntegrationTest`: `withoutARoadDistance…`, `aKnownRoadDistance…` |
| 3 | No invented route data: straight line × 1.30 labelled; road distance shorter than the straight line rejected; no energy without an efficiency figure | VERIFIED | **OPEN: P5-N01** (offline route uses placeholder numbers) | `invalidInputsAreRejected`, `withoutAnyEfficiencyFigureNoEnergyIsInvented`; tracker P5-N01 |
| 4 | Own measured efficiency used only when all telemetry and ≥ 50 km; otherwise catalogue | VERIFIED | PENDING | `enoughMeasuredDrivingReplacesTheCatalogueFigure` |
| 5 | Charging need and minimum stops | VERIFIED | PENDING | `chargingStopsAreALowerBound…` |
| 6 | No external or paid routing, traffic or availability service | VERIFIED (no outbound calls; `pom.xml` unchanged) | PENDING (frontend to confirm) | commit diff |
| 7 | Owner isolation (foreign vehicle → 400 `vehicleId`; no token → 401) | VERIFIED | PENDING | `estimatesAreOwnerScoped`; E2E `43_` |
| 8 | Backend tests pass; live stack | VERIFIED: `JourneyEstimateApiIntegrationTest` 7/7; full regression 193/0/0/0; live E2E 93/93 | — | logs `41_`, `42_`, `43_` |
| 9 | Offline estimate matches the server for the same inputs | N/A | PENDING | — |

**M3 overall: AWAITING REVIEW.** Backend items are verified; the frontend items, including P5-N01, are with Krishna.

## M4: Charging Station Discovery

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | Bounding-box search with connector and power filters, detail | VERIFIED (Phases 3–4, unchanged) | VERIFIED (Phase 4) | `StationApiIntegrationTest` 14/14 |
| 2 | Nearby search: nearest first, straight-line distances, true circle, filters, limit and truncation | VERIFIED | PENDING | `StationNearbyApiIntegrationTest` 6/6; E2E `52_` (1.104 km) |
| 3 | Public, cacheable and rate-limited like the rest of the catalogue | VERIFIED | — | `nearbyIsPublicLikeTheRestOfTheCatalog`; `PublicCatalogRoutesTest` |
| 4 | Static versus live labelling: only `LIVE_TELEMETRY` < 5 min may be called live; no live feed exists | VERIFIED (each status carries its source and time; nothing writes `LIVE_TELEMETRY`) | PARTIAL: "NOT guaranteed live" shown (Phase 4); **P5-N02** invented "Kerala" location | contract §5.2; tracker P5-N02 |
| 5 | No paid or unapproved external station service | VERIFIED (none called) | — | commit diff |
| 6 | Station data source | **AWAITING DECISION (P5-N03)** | — | contract §5.3 |
| 7 | Backend tests pass; live stack | VERIFIED: full regression 199/0/0/0; live E2E 95/95 | — | logs `50_`, `51_`, `52_` |
| 8 | Offline: cached stations with sync age | N/A | VERIFIED cache exists (Phase 4) / PENDING for nearby | — |

**M4 overall: AWAITING REVIEW.** The backend API is verified. P5-N02 (frontend) and P5-N03 (data source decision) are open.

## M5: Charging Session Management

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | Session CRUD, lifecycle transitions, timestamps, late corrections | VERIFIED (Phases 3–4, unchanged) | VERIFIED for logging (Phase 4); lifecycle buttons PENDING | `ChargingSessionApiIntegrationTest` 18/18; E2E `62_` sessions block |
| 2 | No duplicate sessions: idempotent create replay; one session in progress per vehicle (409 `active-session-conflict` with `activeSessionId`) | VERIFIED | PENDING (local prevention, 409 mapping) | `aVehicleChargesInOnlyOneSessionAtATime`, `movingAnActiveSessionOntoABusyVehicle…`; E2E `62_` |
| 3 | Charging never lowers SoC (end ≥ start) | VERIFIED | PENDING | `chargingNeverLowersTheStateOfCharge`; E2E `62_` |
| 4 | Summary: counts by status; completed energy and cost with "N of M" and provenance; no invented average | VERIFIED | PENDING | `summaryTotals…`, `anEmptySummary…`; E2E `62_` (₹20.57/kWh) |
| 5 | Owner isolation (summary filter on another user's vehicle → 404; another user sees zeros) | VERIFIED | PENDING | `summaryIsOwnerScopedAndValidated`; E2E `62_` |
| 6 | Backend tests pass; live stack | VERIFIED: `ChargingSessionLifecycleApiIntegrationTest` 6/6; full regression 205/0/0/0; live E2E 101/101 | — | logs `60_`, `61_`, `62_` |
| 7 | Offline: start/complete offline, then sync to exactly one session | VERIFIED for create (Phase 4) | PENDING re-run with the new rule | — |

**M5 overall: AWAITING REVIEW.** Backend items are verified; the frontend items are with Krishna.

## M6: Notifications and Reminders (PROPOSED; blocked on approvals)

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | Schema proposal is additive and safe on a populated V8 database | VERIFIED on a disposable DB only (32/32) | — | log `70_`; [DB migration report](PHASE5_DB_MIGRATION_REPORT.md) |
| 2 | V9 reviewed and authorized | **BLOCKED: awaiting Krishna** | — | migration report §3.6 |
| 3 | Reminder CRUD, offline-first, sync feed `REMINDER` | NOT STARTED (needs item 2) | NOT STARTED | — |
| 4 | Preferences on the profile (enabled, low-battery threshold, quiet hours) | NOT STARTED (needs item 2) | NOT STARTED | — |
| 5 | Local notifications only; no push service and no push tokens | design VERIFIED (contract §7) | **BLOCKED: `expo-notifications` needs approval** | contract §7 |
| 6 | Owner isolation, account-deletion cascade | VERIFIED at DB level on a disposable DB (composite FK; cascade) | — | log `70_` |

**M6 overall: BLOCKED (proposal ready).** Nothing is applied. Implementation starts after the approvals in migration report §3.6.

## M7: Full Integration and Reliability

| # | Criterion | Backend | Frontend / Android | Evidence |
|---|---|---|---|---|
| 1 | The one-active-session rule holds under parallel requests | VERIFIED: 4 parallel starts → one 201, three 409, one `IN_PROGRESS` row | Local guard: PENDING (Krishna) | logs `81_`, `86_` |
| 2 | Every Phase 5 endpoint is published in OpenAPI; snapshot available for client types | VERIFIED: E2E `openapi` check, `missing=[]`; [snapshot](openapi/evora-api.phase5.json) | Types regenerated: PENDING (Krishna) | log `87_` |
| 3 | Full backend regression on the final head | VERIFIED: 206/0/0/0 | — | log `86_` |
| 4 | Live stack end to end (Keycloak + PostgreSQL + jar), cross-user isolation, sync feed, logout, account deletion | VERIFIED: 102/102 and 20/20; 0 API ERROR lines; 0 credential log lines | Android run: PENDING (Krishna) | log `87_` |
| 5 | Frontend gates on the backend branch | — | VERIFIED: typecheck 0, lint 0, Jest 24/24 | logs `83_`–`85_` |
| 6 | No migration applied, no new dependency, no external service | VERIFIED | VERIFIED (`package.json` unchanged) | [security report](PHASE5_SECURITY_REPORT.md) §1 |

**M7 overall: COMPLETED on the backend side.** The frontend and Android items depend on Krishna's M1–M5 work.
