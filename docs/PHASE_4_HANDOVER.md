# EVORA — Phase 4 Backend Implementation & Handover Report

- **Branch:** `feature/phase4-backend` (from Phase 3 baseline commit `d67a5e75e1f029bee0c5670d7b07cbef4014a132`)
- **Worktree:** `C:\Users\karte\Documents\projects\EVORA-backend-phase3` (`EVORA` main checkout and local `evora_dev` @ `V7` left completely untouched)
- **Identifiers (K8):** Android package `com.evora.app`, iOS bundle `com.evora.app`, OAuth redirect `evora://oauth/callback`, development-only `exp://*`

---

## 1. Stage Execution Summary

| Stage | Scope | Status |
|---|---|---|
| Stage 0 | Frontend Workspace Reconciliation (`feature/frontend-foundation`, `app.json`, `zustand`, `uiStore.ts`, `react-query`) | `COMPLETE` (confirmed missing locally & remotely; `EVORA/main` preserved untouched) |
| Stage 1 | Phase 4 Architecture Contract, Waypoint `v1`, Sync Spec & SQLite Security Note | `COMPLETE` (`docs/PHASE_4_ARCHITECTURE_CONTRACT.md`, `docs/SQLITE_ENCRYPTION_RESEARCH.md`) |
| Stage 2 (`A0-1`) | Public/private SecurityFilterChain split, per-IP rate limiting, HTTP cache headers, OpenAPI per-route security & `@Schema` nullability, Keycloak realm redirect alignment | `COMPLETE` |
| Stage 3 (`A0-2`) | Flyway `V8` migration (`user_sync_state`, `sync_change_log`, `change_seq` triggers across all 6 user-owned tables, PG 17 concurrency/rollback proofs) | `COMPLETE` |
| Stage 4 (`A0-3`) | Normalized payload-hash idempotency (`Vehicles`, `Journeys`, `ChargingSessions`, `Routes`) & `expectedSyncVersion` optimistic concurrency (`PATCH` & `DELETE`) | `COMPLETE` |
| Stage 5 | Reserve SoC non-mutating warning (`targetBelowReserveWarning`), Manual Waypoint Schema `v1` validator, and `GET /api/v1/sync/changes` | `COMPLETE` |
| Stages 6–10, 12–13 | Frontend packages, Expo config, `expo-sqlite` layer, outbox, PKCE auth UI, Android/iOS build & physical-device runtime validation | `BLOCKED` (awaiting `feature/frontend-foundation` branch) |
| Stage 11, 14, 15 | Backend integration/security/concurrency verification, secret hygiene check, and Phase 4 handover documentation | `COMPLETE` (backend scope) |

---

## 2. Backend Artifacts Delivered on `feature/phase4-backend`

1. **Authentication & Public Catalogue Protection (`A0-1`)**:
   - `SecurityConfig`: `@Order(1)` public `GET` filter chain (no `oauth2ResourceServer`) ignoring `Authorization` headers on `/api/v1/health`, `/api/v1/battery-specs/**`, `/api/v1/stations/**`, `/actuator/**`, and `/v3/api-docs/**`; `@Order(2)` chain enforcing JWT + `DeletedAccountGuard` for protected routes and non-GET requests.
   - `PublicCatalogRateLimitFilter`: per-`remoteAddr` token bucket (`60 req/min`, burst `20`), RFC 9457 `429` ProblemDetail + `Retry-After`, bounded IP map, immune to `X-Forwarded-For` spoofing; single-JVM instance scope documented.
   - HTTP cache headers: `Cache-Control: max-age=300, public` on `/api/v1/battery-specs*`; separate `Cache-Control: max-age=60, public` on `/api/v1/stations*`.
   - `OpenApiConfig`: `security: []` emitted on public `GET` paths, `bearerAuth` retained on protected routes, `@Schema` nullability annotations across public catalogue & sync DTOs.
   - `backend/keycloak/evora-realm.json`: `redirectUris` tightened to `["evora://oauth/callback", "exp://*"]` (`exp://*` dev-realm only), `revokeRefreshToken: false` explicit.

2. **Durable Incremental Sync & Flyway `V8` (`A0-2`)**:
   - `V8__offline_sync_cursor_and_idempotency.sql`: adds `evora.user_sync_state`, `evora.sync_change_log`, `change_seq` on all 6 user-owned tables, and `create_payload_hash` on mutable client-idempotent tables.
   - PL/pgSQL `BEFORE`/`AFTER` triggers hold exclusive row lock on `user_sync_state(user_id)` until commit, guaranteeing strict per-user monotonicity, zero snapshot-inversion gaps, and durable tombstones without purging in Phase 4.
   - Services (`UserProfileService`, `VehicleService`, `JourneyService`, `ChargingSessionService`, `BatteryRecordService`) lock `user_sync_state` cleanly via `UserSyncStateRepository.lockForUpdate` before mutating owned records.

3. **Idempotency & Optimistic Concurrency (`A0-3`)**:
   - `IdempotencyHashing` + `IdempotentResult`: canonical normalized SHA-256 digests (`create_payload_hash`, no separate idempotency table) plus advisory `pg_advisory_xact_lock` on client IDs; `201` (new), `200 Idempotent-Replay: true` (identical retry), `409` (payload mismatch or foreign user), `410 Gone` (soft-deleted owner resource).
   - Required `expectedSyncVersion` on `PATCH` (`Update*Request`) and resource `DELETE` (`?expectedSyncVersion=`); `400` if missing/invalid, `409` ProblemDetail (`type: https://evora.app/problems/sync-version-conflict`, `resourceType`, `expectedSyncVersion`, `currentSyncVersion`, `record`) for owners only, `404` for non-owners.

4. **Domain Refinement & Pull Feed (`Stage 5`)**:
   - `JourneyResponse`: preserves exact requested `targetArrivalSocPct` while exposing `vehicleMinReserveSocPct` and `targetBelowReserveWarning`.
   - `WaypointValidator`: enforces Waypoint Schema `v1` (`schemaVersion == 1`, `waypoints` length `2..100`, strictly increasing `sequence >= 0`, 1 `ORIGIN` first, 1 `DESTINATION` last, valid coordinates, `<= 65,536` UTF-8 bytes).
   - `SyncController` & `SyncService`: `GET /api/v1/sync/changes?cursor={cursor}&limit={limit}` (`limit` 1–500, batched hydration without N+1 queries, `fullResyncRequired` signaled cleanly when cursor exceeds server state or falls below retained floor).

---

## 3. Next Steps Once `feature/frontend-foundation` Is Available

1. Apply/upgrade local `evora_dev` from `V7` to `V8` **only after owner authorization and fresh `pg_dump` backup**.
2. Start backend (`dev` profile) and export live OpenAPI JSON from `GET http://localhost:8080/v3/api-docs` to generate frontend TypeScript types.
3. Implement Frontend Stages 6–10 and run Stage 12–13 Android/iOS build + physical-device test checklist inside the recovered frontend workspace.
