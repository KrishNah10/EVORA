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

## M2–M6

Rows are added when each module's contract is published.
