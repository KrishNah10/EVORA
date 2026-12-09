# EVORA Phase 5: Phase 4 Follow-up Tracker

| | |
|---|---|
| Maintained by | Karteya. Updated at every milestone |
| Source | Phase 4 closure report §16 (evidence folder `C:\EVORA_EVIDENCE\phase4_final_execution_20261208\`) |
| Last update | 2026-12-09 (M0–M4) |

Status values: **OPEN** · **IN PROGRESS** · **AWAITING REVIEW** · **AWAITING AUTHORIZATION** · **DEFERRED (accepted)** · **CLOSED**.

| ID | Item | Owner | Status | Evidence | Remaining action |
|---|---|---|---|---|---|
| F5-01 | Backend verification script (`backend/e2e`) out of date | Karteya | **AWAITING REVIEW** (done) | `43a1066`, `3353211`; logs `11_`–`13_`: **81/81 PASS**, deletion client 20/20, exit 0 | Krishna to review; merge with `feature/phase5-backend` |
| F5-02 | ID token in Android logout URL logs | Karteya; Android verification by Krishna | IN PROGRESS (fix done; Android re-check outstanding) | `fe7e494` (fix and Jest test, 27/27); harness `3353211`: Keycloak accepts the POST logout and ends the session | Krishna: Android sign-out with logcat scan showing 0 JWTs |
| F5-03 | Dev test accounts `android.a.d10e2540@example.test` and `android.b.bc3ce045@example.test` | Karteya | AWAITING REVIEW | See below | Krishna decides: keep or delete |
| F5-04 | Pre-V8 backup and `evora_v8_restore_test` | Karteya | AWAITING REVIEW | See below | Krishna decides: keep until Phase 5 acceptance, or delete |
| F5-05 | Temporary build folders `C:\e`, `C:\c`, `C:\ev4` | Karteya | AWAITING AUTHORIZATION | See below | Deletion is a manual step after approval |
| F5-06 | iOS native verification | Karteya and Krishna | DEFERRED (pending environment) | No macOS or Xcode available | Run the checklist below when a Mac is available |

### New findings raised during Phase 5

These are not Phase 4 follow-ups. They are tracked here so that none is lost.

| ID | Item | Owner | Status | Evidence | Remaining action |
|---|---|---|---|---|---|
| P5-N01 | The offline journey route is created with fixed placeholder numbers (130 km, 210 min, 22.5 kWh) in `createJourneyOfflineFirst` (`frontend/src/services/sync/syncEngine.ts`) and synced as if they were real estimates | Krishna (frontend) | **OPEN** | found by inspection during M3. The backend alternative is ready: `POST /api/v1/journey-estimates` (contract §4) | Replace the placeholders with the server estimate online and the same formulas offline ([frontend guide M3](PHASE5_FRONTEND_INTEGRATION_GUIDE.md)) |
| P5-N02 | Station screens show `'Kerala'` when a station has no city or address (`app/(tabs)/stations.tsx` line 141, `app/station/[id].tsx` line 61), and the station tab always searches a fixed Kerala box (lat 9.2–10.8) | Krishna (frontend) | **OPEN** | found by inspection during M4 | Show "Location not listed"; search around the user's chosen point or the map view, using `/stations/nearby` ([frontend guide M4](PHASE5_FRONTEND_INTEGRATION_GUIDE.md)) |
| P5-N03 | No source of station data: no seed and no importer, so discovery shows only manually loaded stations | Krishna (decision) | **AWAITING DECISION** | contract §5.3 | Choose (a) a curated data migration, (b) Open Charge Map with external-service approval, or (c) defer |

---

## F5-01: Backend verification script

**Findings** (Phase 4, run against a disposable stack with Flyway 1–8):

| Failing area | Cause |
|---|---|
| Redirect URI | **confirmed:** `evora://callback`; the realm only allows `evora://oauth/callback` |
| 9 failed checks: `PATCH /me`, vehicle update, route creation and selection, journey/session status changes, session deletion and listing | **attributed in Phase 4** to the Phase 4 contract (required `expectedSyncVersion`, waypoint schema v1, deleted-resource semantics). The cause of each check is confirmed while fixing |
| Cross-user block | **confirmed:** it assumed earlier steps succeeded and crashed with `KeyError: 'id'`, so it never ran |

**Done** (`43a1066`, `3353211`):
- redirect `evora://oauth/callback`;
- `expectedSyncVersion` on every `PATCH`/`DELETE`;
- waypoint schema v1;
- each block isolated, with a missing prerequisite reported as FAIL;
- cross-user checks send valid bodies and versions, so only ownership decides the result;
- new checks: idempotent replay and conflict, stale-version 409, deleted-create 410, sync-feed isolation, archive rules, RP-initiated POST logout;
- exit code 1 on any failure;
- `python -B`, so no `__pycache__`.

**Result:** the 9 Phase 4 failures were confirmed as contract drift; all pass with Phase 4-shaped requests. **Final run (log `13_`): 81 checks, 81 PASS, 0 FAIL**, deletion client 20/20, 0 API ERROR lines, 0 bearer tokens in API logs. The DB credential-column check now excludes the 4 V8 `create_payload_hash` fingerprint columns and reports 0.

## F5-02: Logout token logging

**Root cause** (verified in code, 2026-12-09). In `frontend/src/services/auth/oidcClient.ts`, `KeycloakOidcAdapter.endSession` calls:

```
fetch(GET <end_session_endpoint>?id_token_hint=<ID token>&post_logout_redirect_uri=…)
```

React Native's Android networking stores cookies through the WebView `CookieManager`. Keycloak dev runs over plain http and sends `Secure` cookies, so Chromium logs `Strict Secure Cookie policy … for <full URL>`. That puts the ID token in logcat. The application itself never logs it.

**Fix (proposed, frontend file, separate branch):**
- `POST` the end-session request with `Content-Type: application/x-www-form-urlencoded`, carrying `id_token_hint`, `client_id` and `post_logout_redirect_uri` in the **body**. OIDC RP-Initiated Logout 1.0 allows POST, and Keycloak supports it.
- No token appears in any URL. Logout semantics are unchanged (best effort; the local wipe always happens).
- Regression test: a Jest test asserting the request URL contains no token, and that the method is POST with the body fields.

**Done:** `fe7e494` on `fix/f5-02-logout-token-in-url`, with `oidcLogout.test.ts` (3 tests). Typecheck 0, lint 0, Jest 7 suites / 27 tests (logs `20_`–`22_`). The live harness proves Keycloak 26.8.2 accepts the form POST: 302 to `evora://oauth/callback`, and that login's refresh token is then `invalid_grant` (log `13_`).

**Outstanding:** Android re-check by Krishna. Sign out on the emulator and scan logcat for `eyJ…` (expect 0).

**HTTPS outside dev:** any non-dev issuer must be `https://` (Keycloak `sslRequired=external` already refuses plain http from non-local addresses). Recorded in the security report.

## F5-03: Dev test accounts

**State** (`evora_dev`, 2026-12-09):

| Account | Subject | Data |
|---|---|---|
| `android.a.d10e2540@example.test` | `53cba8f0-…0048` | 1 profile, 1 vehicle ("Offline Android Car"), `last_change_seq` 2 |
| `android.b.bc3ce045@example.test` | `4dc90392-…90c6` | 1 profile, `last_change_seq` 1 |

Both also exist in dev Keycloak. Their passwords were discarded in Phase 4, so the accounts **cannot be signed into** and have no regression value.

**Recommendation:** delete both (Keycloak user plus `evora_dev` rows through the account-deletion flow or the admin console) once Krishna approves. Phase 5 Android tests should register fresh throwaway users per run. **Not deleted.**

## F5-04: V8 backup and restore artifacts

| Artifact | State | Purpose |
|---|---|---|
| `C:\EVORA_BACKUPS\evora_dev_pre_v8.dump` (74,213 bytes, SHA-256 `8E9437B6…D3C70A`, plus `.sha256` and `_contents.txt`) | intact, hash re-verified at Phase 4 closure | the only pre-V8 restore point of `evora_dev` |
| `evora_v8_restore_test` database (same container) | Flyway **V7**, 8.5 MB | proof that the backup restores; rollback rehearsal target |

**Recommendation:**
- Keep both until Phase 5 is accepted, because Phase 5 may add migrations V9 and later.
- Afterwards, drop `evora_v8_restore_test` and archive the dump off-machine, or delete it.
- **Nothing deleted.**

## F5-05: Temporary build folders

**Inspected 2026-12-09, read-only.** This corrects the Phase 4 closure report, which attributed all of `C:\e` to the Stage 6 build.

| Path | Size / files | What it is | Still needed? |
|---|---|---|---|
| `C:\e\f` | most of 2.0 GB / about 87k files | Phase 4 Stage 6 export of `216aada:frontend`: `node_modules`, a generated `android/`, Gradle output, the APK. Contains only the standard React Native template `android/app/debug.keystore` (public, not a secret) | **No.** Reproducible with `git archive` |
| `C:\e\app` (101 MB), `C:\e\expomodule` (52 MB), `C:\e\reactnativ` (9 MB) | CMake `Debug`/`tools` trees, last written 2026-12-08 16:43–21:25 | **CMake staging folders of the `EVORA-frontend-phase4` worktree build** (its generated `android/app/build.gradle` sets `buildStagingDirectory = file("C:/e/app")`) | Regenerable, but they belong to the frontend worktree build. **Krishna to confirm** |
| `C:\c` | 100 MB / 123 files | CMake staging of the Stage 6 export build (`Debug`, `tools`) | **No** |
| `C:\ev4` | empty | leftover of the first Stage 6 export location | **No** |

**Recommendation:**
- Delete `C:\e\f`, `C:\c` and `C:\ev4` now.
- Delete `C:\e\app`, `C:\e\expomodule` and `C:\e\reactnativ` once Krishna confirms the frontend worktree no longer needs them; the next native build recreates them.
- Use Git Bash `rm -rf` on each **named** subfolder (PowerShell fails on the deep paths). Never delete the drive-level parent recursively.
- Automated deletion of top-level folders is blocked by tool policy, so **a person must run it**.

## F5-06: iOS native verification

- **Deferred because** there was no macOS or Xcode in Phase 4 and none is on the Windows development machine.
- **Environment needed:**
  - macOS with Xcode compatible with Expo SDK 58 / React Native 0.88;
  - CocoaPods;
  - an iOS Simulator (and optionally a device);
  - Node 22;
  - access to the dev Keycloak and API, from the simulator over the host network, or from a device over LAN with HTTPS or explicit ATS exceptions for dev.
- **Checklist** (each item needs a log or screenshot):
  1. `npx expo prebuild --platform ios`, `pod install`, then a Debug build runs on the simulator.
  2. Native SQLite self-test: **ALL SQLITE CHECKS PASSED**.
  3. Keycloak PKCE sign-in through `ASWebAuthenticationSession`, with redirect `evora://oauth/callback`.
  4. Offline create (vehicle, journey, session, battery record) puts items in the outbox.
  5. Kill and relaunch: the outbox and data persist.
  6. Reconnect sync: server rows exist with the same ids, and the cursor advances.
  7. Repeated sync creates no duplicates.
  8. Sign out, then a second user: no data leaks.
  9. Logout carries no token in any URL or log (F5-02).
  10. Local notifications (M6): permission prompt, scheduling, delivery.
- **Rule:** iOS is **never** reported as verified without this evidence.
