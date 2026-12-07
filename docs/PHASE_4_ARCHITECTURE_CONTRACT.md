# EVORA — Phase 4 Architecture, API & Sync Contract

- **Branch baseline:** Phase 3 merge commit `d67a5e75e1f029bee0c5670d7b07cbef4014a132`
- **Worktree:** Backend Phase 4 worktree (`feature/phase4-backend`)
- **Application Identifiers (K8):** Android package `com.evora.app`, iOS bundle `com.evora.app`, OAuth redirect URI `evora://oauth/callback`, development-only `exp://*`
- **Status:** Stage 1 reconciled specification (authoritative for Backend Stages 2–5 & 11/14/15; Frontend implementation deferred/blocked until `feature/frontend-foundation` is supplied)

---

## 1. Stage 0 Workspace Reconciliation Summary

Exhaustive inspection across all local repositories, branches, tags, stashes, GitHub PRs (`#1`–`#12`), and Windows/WSL directories established:

- The backend Phase 3 baseline (`d67a5e7`) is intact and verified.
- The previously referenced frontend deliverables (`feature/frontend-foundation`, updated `frontend/app.json` with `com.evora.app` / `evora`, `zustand@^5.1.0`, `uiStore.ts`, `@tanstack/react-query@^5.108.6`) **do not exist** in `EVORA` (`main`), on `origin`, or in any local checkout on this machine.
- Per EVORA Phase 4 isolation rules:
  - Missing frontend files are **not recreated**.
  - **Frontend, Android, and iOS execution stages (Stages 6–10, 12–13) are `BLOCKED`** pending delivery of `feature/frontend-foundation`.
  - **Backend Phase 4 stages (`A0-1`, `A0-2` / `V8`, `A0-3`, Waypoints & Sync API, Security/Contract tests, and Backend Release Docs) proceed independently** in this backend worktree.

---

## 2. Authentication & Security Boundaries (Keycloak + Spring Security)

### 2.1 Identity & Token Model (K8)

| Setting | Value | Scope |
|---|---|---|
| Keycloak realm | `evora` (`backend/keycloak/evora-realm.json`) | Dev / Self-hosted OIDC |
| Public mobile client | `evora-mobile` (Authorization Code + PKCE `S256`) | Native mobile |
| Android package / iOS bundle | `com.evora.app` | Mobile app identifiers |
| Production OAuth redirect URI | `evora://oauth/callback` | Registered in `evora-mobile` |
| Expo Go redirect wildcard | `exp://*` | **Development realm only** |
| Access token audience | `evora-api` (via protocol mapper) | Verified by Spring Resource Server |
| Access token lifespan | `300` seconds | Keycloak realm setting |
| Refresh token rotation (`revokeRefreshToken`) | Disabled (`false`) for Phase 4 single-flight refresh stability | Re-evaluated in Phase 6 |
| Token storage target (mobile) | OS hardware-backed secure storage (`expo-secure-store`) | Tokens never stored in SQLite |

### 2.2 Public Read-Only Catalogue Routes vs. Protected Routes (`A0-1`)

Spring Security is split into two ordered `SecurityFilterChain` beans:

1. **`@Order(1)` Public `GET` Chain (`publicGetSecurity`)**:
   - Matches strictly `HttpMethod.GET` on:
     - `/api/v1/health`
     - `/api/v1/battery-specs` and `/api/v1/battery-specs/**`
     - `/api/v1/stations` and `/api/v1/stations/**`
     - `/actuator/health`, `/actuator/health/**`, `/actuator/info`
     - `/v3/api-docs`, `/v3/api-docs/**`
   - **Does NOT configure `.oauth2ResourceServer(...)`** and is skipped by `DeletedAccountGuard`.
   - Any `Authorization` header (missing, malformed, expired JWT, untrusted issuer, or deleted-account JWT) is **completely ignored** so offline-first guests and signed-in users with stale tokens can always browse shared catalogues.
2. **`@Order(2)` Protected API Chain (`apiSecurity`)**:
   - Enforces `.oauth2ResourceServer(jwt)` on every other endpoint and non-`GET` method (including any non-`GET` attempt against public paths).
   - `DeletedAccountGuard` immediately rejects tokens whose `sub` appears in `evora.deleted_accounts` (`403 Forbidden`, RFC 9457 ProblemDetail).
   - User identity comes strictly from validated `jwt.getSubject()`. Body/query `userId` values are ignored or rejected where inapplicable.

---

## 3. Caching, Rate Limiting & OpenAPI Hygiene (`A0-1`)

### 3.1 HTTP Cache-Control Policy

| Route Group | `Cache-Control` Policy | Configurable Property | Rationale |
|---|---|---|---|
| `GET /api/v1/battery-specs`, `/api/v1/battery-specs/{specId}` | `public, max-age=300` (`5 minutes`) | `evora.cache.battery-spec-max-age` (`300s`) | Static seeded manufacturer specs rarely change |
| `GET /api/v1/stations`, `/api/v1/stations/{stationId}` | `public, max-age=60` (`1 minute`) | `evora.cache.station-max-age` (`60s`) | Station operational & connector availability updates independently from vehicle specs |

### 3.2 In-Process Public Catalogue Rate Limiter

- **Protected routes:** Only `GET /api/v1/battery-specs*` and `GET /api/v1/stations*` (does not apply to `/api/v1/health`, `/actuator/**`, or authenticated endpoints).
- **Algorithm:** Per-client-IP token bucket (`PublicCatalogRateLimitFilter`, ordered before Spring Security).
- **Parameters:** `capacity = 20` (burst allowance), sustained refill = `60 requests / minute` (`1 token / second`).
- **IP resolution:** Uses `request.getRemoteAddr()` directly (does **not** trust unconfigured `X-Forwarded-For` headers, preventing trivial header-spoofing bypasses).
- **Throttle response:** `HTTP 429 Too Many Requests`, `Retry-After` integer seconds (`>= 1`), and `application/problem+json` RFC 9457 body (`type: "https://evora.app/problems/rate-limit-exceeded"`).
- **Memory safety:** Bounded bucket map with stale-entry eviction to prevent heap exhaustion under IP churn.
- **Deployment limitation (single-instance scope):** The in-process limiter applies per JVM instance. Multi-instance horizontal scaling in Phase 6 requires an external gateway / Redis-backed distributed limiter in front of the API.

### 3.3 OpenAPI Contract Hygiene

- Global `OpenAPI` definition retains `bearerAuth` security scheme.
- An `OpenApiCustomizer` explicitly clears operation-level `security: []` **only** on public `GET` operations (`/api/v1/health`, `/api/v1/battery-specs`, `/api/v1/battery-specs/{specId}`, `/api/v1/stations`, `/api/v1/stations/{stationId}`), ensuring generated TypeScript clients do not force bearer tokens on public catalogue reads.
- All response/request DTO fields accurately declare `@Schema(nullable = true, ...)` when nullable so generated TypeScript union types (`| null`) reflect reality.

---

## 4. Minimum Reserve SoC & Manual Waypoints Contract

### 4.1 Reserve SoC & Arrival SoC

- `vehicles.min_reserve_soc_pct`: range `[0.00, 50.00]`, default `15.00`.
- `journeys.target_arrival_soc_pct`: range `[0.00, 100.00]`; defaults to the selected vehicle's `min_reserve_soc_pct` if omitted during journey creation.
- **Non-mutating warning rule:** If a caller sets `targetArrivalSocPct < vehicle.minReserveSocPct`, the backend preserves the requested `targetArrivalSocPct` intact (never silently rewrites it) and sets `targetBelowReserveWarning = true` on `JourneyResponse` (alongside `vehicleMinReserveSocPct`) so clients can surface an explicit UI warning.

### 4.2 Manual Waypoint JSON Schema `v1` (`waypoints_summary_json`)

`CreateJourneyRouteRequest.waypointsSummary` is optional (`null` allowed). When supplied, it MUST conform strictly to schema `v1`:

```json
{
  "schemaVersion": 1,
  "waypoints": [
    {
      "sequence": 0,
      "type": "ORIGIN",
      "latitude": 9.931233,
      "longitude": 76.267304,
      "name": "Kochi",
      "socPct": 85.00
    },
    {
      "sequence": 1,
      "type": "CHARGING_STOP",
      "latitude": 10.026100,
      "longitude": 76.312500,
      "name": "Edappally Fast Charger",
      "stationId": "11111111-1111-1111-1111-111111111111",
      "socPct": 80.00,
      "chargeDurationMinutes": 25
    },
    {
      "sequence": 2,
      "type": "DESTINATION",
      "latitude": 10.088933,
      "longitude": 77.059525,
      "name": "Munnar",
      "socPct": 22.50
    }
  ]
}
```

| Rule | Constraint | Failure Response |
|---|---|---|
| Schema version | Required integer, must equal `1`; unsupported/missing versions rejected | `400 Bad Request` (`waypointsSummary.schemaVersion`) |
| Array size | Required non-empty array, `2 <= length <= 100` | `400 Bad Request` (`waypointsSummary.waypoints`) |
| Ordering & endpoints | Integer `sequence >= 0` strictly increasing (`wp[i].sequence > wp[i-1].sequence`); first element `type = ORIGIN`, last element `type = DESTINATION`; exactly one `ORIGIN` and one `DESTINATION` | `400 Bad Request` |
| Allowed `type` enum | `ORIGIN`, `CHARGING_STOP`, `WAYPOINT`, `DESTINATION` | `400 Bad Request` |
| Coordinates | Required numbers: `latitude in [-90, 90]`, `longitude in [-180, 180]` | `400 Bad Request` |
| Optional metadata | `name` (string <= 180 chars if present), `stationId` (valid UUID string), `socPct` (`0..100`), `chargeDurationMinutes` (integer `0..1440`) | `400 Bad Request` |
| Payload size | Serialized compact canonical UTF-8 JSON `<= 65,536` bytes (`64 KiB`) | `400 Bad Request` |

---

## 5. Idempotency & Optimistic Concurrency Control (`A0-3`)

### 5.1 Idempotency Without a Separate Idempotency Table

Scope: Client-generated-ID `POST` creates for **Vehicles**, **Journeys**, **Charging Sessions**, and **Journey Routes** (`POST /api/v1/journeys/{journeyId}/routes`).

When `id` is supplied, the resource stores a SHA-256 hex digest (`create_payload_hash`, `varchar(64)`) of a canonical JSON representation of the create request:
- Lexicographically sorted JSON keys, UTF-8 encoding, SHA-256 lowercase hex.
- Fields normalized identically to service storage rules (`strip` + `blankToNull`, uppercased VIN/registration number, `BigDecimal` rounded/scaled cleanly, `coordinate` 6-decimal `HALF_UP`, default enum fallbacks applied deterministically, timestamps truncated to microseconds).
- **Excludes** server-generated state (`createdAt`, `updatedAt`, `syncVersion`, `changeSeq`, server-assigned `routeVersion`, server-clock defaults when omitted).
- Protected against concurrent duplicate `POST` races using `pg_advisory_xact_lock` keyed on `id`.

Response Matrix when client `id` already exists:

| Condition | HTTP Status | Headers / Body |
|---|---|---|
| Existing row owned by same user, `deleted_at IS NULL`, hash matches | `200 OK` | Header `Idempotent-Replay: true` + current stored resource DTO |
| Existing row owned by same user, `deleted_at IS NULL`, hash differs (or null) | `409 Conflict` | RFC 9457 ProblemDetail (`type: "https://evora.app/problems/idempotency-conflict"`) |
| Existing row owned by same user, `deleted_at IS NOT NULL` | `410 Gone` | RFC 9457 ProblemDetail (`type: "https://evora.app/problems/resource-deleted"`) |
| Existing row owned by a **different** user | `409 Conflict` | Generic RFC 9457 ProblemDetail with zero cross-tenant disclosure |

### 5.2 Optimistic Concurrency Control (`expectedSyncVersion`)

Scope: All `PATCH` endpoints (`PATCH /api/v1/me`, `PATCH /api/v1/vehicles/{id}`, `PATCH /api/v1/journeys/{id}`, `PATCH /api/v1/charging-sessions/{id}`) and resource `DELETE` endpoints (`DELETE /api/v1/vehicles/{id}`, `DELETE /api/v1/journeys/{id}`, `DELETE /api/v1/charging-sessions/{id}`).
*(Account erasure `DELETE /api/v1/me?confirm=true` uses explicit `confirm=true` and does not take `expectedSyncVersion`.)*

- **`PATCH`:** `expectedSyncVersion` (`@NotNull @Min(1)`) is required in the JSON request body.
- **`DELETE`:** `expectedSyncVersion` query parameter (`?expectedSyncVersion=N`, must be `>= 1`) is required.
- **Missing or `< 1`:** `400 Bad Request` RFC 9457 ProblemDetail naming `expectedSyncVersion`.
- **Non-owner or missing resource:** `404 Not Found` (never `409`, preventing cross-tenant version enumeration).
- **Owner mismatch (`expectedSyncVersion != resource.syncVersion`):** `409 Conflict` (`application/problem+json`) with extension properties:
  - `type`: `"https://evora.app/problems/sync-version-conflict"`
  - `expectedSyncVersion`: client value
  - `currentSyncVersion`: server's current `syncVersion`
  - `resourceType`: e.g. `"VEHICLE"`, `"JOURNEY"`, `"CHARGING_SESSION"`, `"USER_PROFILE"`
  - `record`: full serialized current server DTO for owner inspection/reconciliation

---

## 6. Durable Incremental Sync & Flyway `V8` Design (`A0-2`)

### 6.1 Why Global Postgres `SERIAL` Cannot Be Used

A global `BIGSERIAL` increments outside MVCC commit order: if Transaction A allocates `seq = 10` and Transaction B allocates `seq = 11` and commits before Transaction A finishes, a sync reader polling `cursor = 9` sees `11`, advances its cursor to `11`, and permanently misses `10` once Transaction A commits.

### 6.2 Locked Per-User Counter Architecture (`user_sync_state`)

Flyway `V8` introduces:
1. **`evora.user_sync_state`**:
   - `user_id uuid PRIMARY KEY REFERENCES evora.user_profiles(id) ON DELETE CASCADE`
   - `last_change_seq bigint NOT NULL DEFAULT 0`
   - `min_available_change_seq bigint NOT NULL DEFAULT 1`
   - `updated_at timestamptz NOT NULL DEFAULT now()`
2. **`evora.sync_change_log`**:
   - Append-only durable change feed (`PRIMARY KEY (user_id, change_seq)`), recording `(user_id, change_seq, entity_type, entity_id, parent_id, operation ['UPSERT'|'DELETE'], sync_version, deleted, deleted_at, occurred_at)`.
   - Never purged automatically in Phase 4 so soft deletes (`deleted_at`) never fall out of incremental sync.
3. **`change_seq bigint NOT NULL` on all 6 user-owned tables** (`user_profiles`, `vehicles`, `journeys`, `journey_routes`, `charging_sessions`, `battery_consumption_records`) + `create_payload_hash varchar(64)` on the 4 client-idempotent mutable resource tables (`vehicles`, `journeys`, `journey_routes`, `charging_sessions`).
4. **Database Trigger Allocation & Commit Serialization**:
   - `evora.next_user_change_seq(p_user_id uuid)` executes `INSERT ... ON CONFLICT (user_id) DO UPDATE SET last_change_seq = last_change_seq + 1` (or `UPDATE` on the already-provisioned row), acquiring a transaction-scoped row lock on `user_sync_state` for `p_user_id` that is **held until `COMMIT` or `ROLLBACK`**.
   - Transaction B for the same user blocks on that row lock until Transaction A commits (or rolls back). Thus:
     - Sequences are strictly monotonic (`1, 2, 3, ...`) per user with zero cross-tenant leakage.
     - Higher `change_seq` can **never** commit before lower `change_seq` for that user.
     - Rolled-back writes leave zero dangling sequence gaps in `sync_change_log`.
   - Service transactions also acquire the `user_sync_state` lock (`lockUserSyncState(userId)`) before multi-row updates (such as toggling default vehicle/selected route) to preserve canonical lock ordering and eliminate deadlocks.
   - `DELETE /api/v1/me` sets a transaction-local GUC (`evora.deleting_account_id`) in a `BEFORE DELETE` trigger on `user_profiles` so cascaded wipes clear `sync_change_log` and `user_sync_state` cleanly without attempting orphaned writes.

### 6.3 Incremental Pull API: `GET /api/v1/sync/changes?cursor={cursor}&limit={limit}`

- Default `cursor = 0`, default `limit = 100`, max `limit = 500` (`400 Bad Request` if `cursor < 0` or `limit < 1` or `limit > 500`).
- Ensures user profile exists (respecting `deleted_accounts` `403` guard).
- **Cursor validity & full-resync semantics:**
  - If `cursor > serverLastChangeSeq` (e.g., server DB reset/rebuilt behind client) OR `cursor > 0 && cursor < (minAvailableChangeSeq - 1)` (future compaction), responds with `200 OK`:
    `{ fullResyncRequired: true, fullResyncReason: "CURSOR_AHEAD_OF_SERVER" | "HISTORY_COMPACTED", nextCursor: 0, latestCursor: ..., hasMore: false, changes: [] }`.
    Client clears local synced cursor / server-mirrored records, preserves unsynced local outbox entries, and re-pulls from `cursor = 0`.
  - Otherwise reads `WHERE user_id = :userId AND change_seq > :cursor ORDER BY change_seq ASC LIMIT :limit + 1`.
  - Hydrates current DTO payloads via batched owner-scoped `IN (...)` queries per entity type (at most 1 query per entity type per page, zero N+1 queries) and returns items in exact `change_seq ASC` creation/mutation order so parent entities (`USER_PROFILE`, `VEHICLE`, `JOURNEY`) always appear before dependent children during `cursor = 0` initial hydration.
