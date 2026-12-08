# EVORA — Offline SQLite Alignment & Encryption Research Note

- **Scope:** Phase 4 Section 4.13 Research Deliverable (`Stage 1`)
- **Frontend runtime baseline (inspected on `main`):** Expo `~58.1.1`, React Native `0.88.1`
- **Constraint check:** Per EVORA Phase 4 dependency rules, no native encryption dependencies (e.g., SQLCipher native modules) are added or enabled in Phase 4 without explicit architecture approval.

---

## 1. Security Boundary: What Must Be Protected vs. What Lives in SQLite

| Data Category | Storage Location | Justification |
|---|---|---|
| OIDC Access Token, Refresh Token, ID Token, PKCE verifier | **OS Hardware Keystore only** (`expo-secure-store` backed by Android Keystore / iOS Keychain) | Never persisted in SQLite, AsyncStorage, logs, or Redux/Zustand persistence |
| Cached EV Battery Specs & Charging Stations (`vehicle_battery_specs`, `charging_stations`, `charging_connectors`) | Plain local SQLite | Non-personal public reference data already readable without authentication |
| User Vehicles (`nickname`, `registration_number`, `vin`), Journeys, Routes, Charging Sessions, Battery Consumption Records, Offline Sync Outbox | Local SQLite (application private sandbox) | Contains user PII (VIN, registration plate, travel coordinates/history, session costs) and offline operational queue |

---

## 2. Plain `expo-sqlite` vs. SQLCipher Evaluation (Expo SDK 58 / RN 0.88)

### Option A: Unencrypted `expo-sqlite` inside OS App Sandbox (Phase 4 Baseline Decision)
- **Mechanism:** Uses standard `expo-sqlite` stored in the OS-protected application sandbox directory, protected at rest by Android Full-Disk / File-Based Encryption (FBE) and iOS Data Protection (`NSFileProtectionCompleteUnlessOpen` / keychain defaults) whenever the device passcode is set.
- **Pros:**
  - Zero native build complexity or ABI drift across Android `arm64-v8a` / `x86_64` and iOS targets.
  - Works out of the box with Expo managed/prebuild plugins and local unit testing.
  - Fastest SQLite WAL read/write throughput for corridor telemetry ingestion and sync batching.
- **Security Residual Risk:**
  - Rooted/jailbroken devices, unlocked ADB debug builds (`android:allowBackup="true"` unless explicitly disabled!), or physical forensic extraction while unlocked could read raw SQLite files.
- **Mandatory Hardening (even with Option A):**
  1. Set `android:allowBackup="false"` (or strict backup exclusion rules for user DB + sync outbox) in Android manifest/config so cloud OS backups never exfiltrate unencrypted user trip/VIN databases.
  2. Erase all local SQLite user tables (`user_profiles`, `vehicles`, `journeys`, `journey_routes`, `charging_sessions`, `battery_consumption_records`, `sync_outbox`, `sync_meta`) immediately on **Logout** and **Account Deletion**, leaving public catalogue caches clean.
  3. Zero tokens or credentials inside SQLite at any time.

### Option B: `expo-sqlite` with `useSQLCipher: true` (Future Phase 6 Production Hardening)
- **Mechanism:** `expo-sqlite` supports SQLCipher via config plugin (`["expo-sqlite", { "enableSQLCipher": true }]`), requiring a 256-bit DB encryption key stored in `expo-secure-store` (or derived per installation with OS Keystore wrapping) and applied via `PRAGMA key = ...` immediately on DB open before any schema read/write.
- **Feasibility & Caveats:**
  - Requires native dev-client / EAS prebuild (`expo run:android` / `expo run:ios`), incompatible with plain Expo Go.
  - Adds ~1–2 MB per ABI binary size and slight PRAGMA key/page decryption overhead on large corridor scans.
  - **Key-loss / migration risk:** Changing an app from plain SQLite (Option A) to SQLCipher (Option B) on existing devices requires explicit `sqlcipher_export(...)` one-time database migration during upgrade; silently flipping `useSQLCipher` on an existing unencrypted DB file fails to open it.
  - **Backup/recovery risk:** If OS backup restores the SQLite file WITHOUT the Android Keystore entry (`SharedPreferences`/Keystore keys are device-bound), the database is unrecoverable and requires full server resync (which our durable `GET /api/v1/sync/changes?cursor=0` protocol already handles cleanly once corrupt local state is wiped).

---

## 3. Recommendation for Phase 4 -> Phase 6

1. **Phase 4 Baseline:** Keep **plain `expo-sqlite` in private app sandbox** with strict `allowBackup="false"`, zero auth tokens in SQLite, and deterministic user-data wipe on logout/delete — **do not add unapproved SQLCipher dependencies during Phase 4**.
2. **Design Compatibility Guarantee:** Isolate all SQLite open/init calls behind a single `DatabaseProvider` / `openEvoraDatabase()` adapter so Phase 6 hardening can introduce `useSQLCipher` + Keystore-wrapped key + one-time migration (`sqlcipher_export`) cleanly behind the same storage boundary without rewriting sync/repository logic.
