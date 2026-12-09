# EVORA Phase 5: Follow-up Closure Report

| | |
|---|---|
| Prepared by | Karteya. Approver: Krishna |
| Date | 2026-12-09 |
| Details and evidence | [PHASE5_FOLLOWUP_TRACKER.md](PHASE5_FOLLOWUP_TRACKER.md) |

**Closure rule.** An item is **CLOSED** only with executed evidence and, where the brief requires it, Krishna's decision. Nothing below was deleted, reset or applied without authorization.

## 1. Phase 4 follow-ups (F5-01 to F5-06)

| ID | Item | Final status | What was done (evidence) | What closes it |
|---|---|---|---|---|
| F5-01 | Backend verification script out of date | **READY TO CLOSE (awaiting review)** | Harness rewritten into independent blocks for the Phase 4/5 contract, extended in Phase 5. Final run (log `87_`): see the [test evidence](PHASE5_TEST_EVIDENCE.md) | Krishna reviews PR #15 |
| F5-02 | ID token in Android logout URL logs | **IN PROGRESS** | Fix `fe7e494` (POST form body); Jest 27/27; live Keycloak accepts the POST and ends the session (log `13_`); PR #16, CI green | Krishna: Android sign-out with a logcat scan showing 0 JWTs, then merge PR #16 |
| F5-03 | Two dev test accounts with discarded passwords | **AWAITING DECISION** | Inspected, read-only. Both are unusable (passwords discarded); data is 1 vehicle and 2 profiles. **Not deleted** | Krishna approves deletion (recommended) or keeps them |
| F5-04 | Pre-V8 backup and `evora_v8_restore_test` | **AWAITING DECISION (keep for now)** | Hash re-verified at Phase 4 closure. **Nothing deleted.** Recommended: keep until V9 is applied or rejected and Phase 5 is accepted | Krishna decides after Phase 5 acceptance |
| F5-05 | Temporary build folders `C:\e`, `C:\c`, `C:\ev4` | **AWAITING AUTHORIZATION** | Inspected file by file. Corrected the Phase 4 attribution: `C:\e\app`, `C:\e\expomodule` and `C:\e\reactnativ` belong to the frontend worktree build. `C:\e\f`, `C:\c` and `C:\ev4` are safe to delete. **Nothing deleted** (tool policy blocks automated top-level deletes; a person runs the named-folder commands) | Krishna confirms; a person deletes the named subfolders |
| F5-06 | iOS native verification | **DEFERRED (accepted)** | 10-item checklist written. **iOS is not claimed as verified** | Run the checklist on macOS with Xcode |

## 2. New findings raised during Phase 5

| ID | Finding | Status | Owner | Fix |
|---|---|---|---|---|
| P5-N01 | The offline journey route uses fixed placeholder numbers (130 km / 210 min / 22.5 kWh) | **OPEN** | Krishna | Use `/journey-estimates` online and the same formulas offline (frontend guide M3) |
| P5-N02 | Station screens show "Kerala" for a missing location; the stations tab searches a fixed Kerala box | **OPEN** | Krishna | "Location not listed"; nearby search around a chosen point (frontend guide M4) |
| P5-N03 | No station data source (no seed, no importer) | **AWAITING DECISION** | Krishna | Curated data migration, Open Charge Map (needs external-service approval), or defer (contract §5.3) |

## 3. Decisions requested from Krishna (single list)

1. **PR #15** (`feature/phase5-backend`): review and merge. CI green at `71865c3`, the head at the time of writing; re-check on the final head.
2. **PR #16** (F5-02): the Android logcat re-check, then merge.
3. **F5-03:** delete the two test accounts? (recommended: yes)
4. **F5-04:** keep the backup and restore DB until Phase 5 acceptance? (recommended: yes)
5. **F5-05:** confirm the folder deletions listed above.
6. **V9 migration and `expo-notifications`:** approve, change or reject (see the [DB migration report §3.6](PHASE5_DB_MIGRATION_REPORT.md)).
7. **P5-N03:** the station data source.
8. The module decisions in contract §1.9, §3.7, §4.4, §5.5, §6.5 and §7.5.
