# EVORA Phase 5: API Contracts

| | |
|---|---|
| Owner | Karteya (backend). Reviewer and approver: Krishna |
| Baseline | `main` @ `216aada` (code), Flyway V8 |
| Status | **M1 Vehicle Management: published for review.** M2–M6: not started |

This is the single authoritative Phase 5 API contract. It builds on, and does not repeat, the Phase 4 rules in [PHASE_4_ARCHITECTURE_CONTRACT.md](../PHASE_4_ARCHITECTURE_CONTRACT.md):
- authentication boundaries (§2);
- idempotency and optimistic concurrency (§5);
- the incremental sync feed (§6).

The live OpenAPI document is served at `/v3/api-docs` and needs a token.

---

## 0. Conventions (all modules)

### 0.1 Base URL and authentication

- **Base URL:**
  - dev: `http://localhost:8080`;
  - Android emulator: `http://localhost:8080` over `adb reverse tcp:8080 tcp:8080`.
- **Versioned prefix:** `/api/v1`.
- **Token:** a Keycloak access token from realm `evora`, client `evora-mobile`, obtained with PKCE S256. Send it as `Authorization: Bearer <access token>` on every route except the public catalogue routes:
  - `GET /api/v1/health`;
  - `GET /api/v1/battery-specs/**`;
  - `GET /api/v1/stations/**`.

  The token must be RS256-signed by the realm, unexpired, and carry `aud` containing `evora-api`. ID tokens are rejected.
- **Owner:** always the token's `sub`. A `userId` in a request body is ignored.

### 0.2 Headers

| Header | When |
|---|---|
| `Authorization: Bearer …` | every protected request |
| `Content-Type: application/json` | requests with a body |
| `Idempotent-Replay: true` (response) | a `POST` create that matched an earlier create with the same client id and payload |
| `Location` (response) | `201 Created` |

### 0.3 Error body (RFC 9457 Problem Details)

Every error is `application/problem+json`:

```json
{
  "title": "Invalid request",
  "status": 400,
  "detail": "One or more fields are invalid.",
  "errors": [{ "field": "nickname", "message": "must not be blank" }]
}
```

| Status | `title` | Meaning | Extra fields |
|---|---|---|---|
| 400 | `Invalid request` | Bean validation or business rule failed, or a malformed path/query value (e.g. a non-UUID id or an unknown enum) | `errors[]` (`field`, `message`), except for malformed path/query values |
| 401 | — | Missing, invalid, tampered or expired token. Has `WWW-Authenticate: Bearer`; no body is guaranteed | — |
| 403 | `Account deleted` | Token belongs to an account that was deleted | — |
| 404 | `Not found` | Resource missing, **soft-deleted**, or owned by someone else. These cases are deliberately indistinguishable | — |
| 409 | `Conflict` | Unique-constraint clash (e.g. VIN already used by this owner), or an idempotency key reused with a different payload / by another owner | — |
| 409 | `Sync version conflict` | `expectedSyncVersion` ≠ the server's current version | `resourceType`, `expectedSyncVersion`, `currentSyncVersion`, `record` (current server copy) |
| 410 | `Resource deleted` | A create replay names a client id whose record was deleted since | — |
| 413 | `Payload too large` | Body over the request-size limit (default 1 MiB) | — |
| 500 | `Internal error` | Unexpected; no internals are leaked | — |

### 0.4 Sync fields on every user-owned record

| Field | Meaning |
|---|---|
| `id` | UUID. **Clients should generate it** (v4) so offline creates are idempotent |
| `syncVersion` | starts at 1 and increments on every server-side change. Echo it as `expectedSyncVersion` on `PATCH` and `DELETE` |
| `changeSeq` | the per-user feed position of the last change (`GET /api/v1/sync/changes`) |
| `clientUpdatedAt` | optional client timestamp, stored as given (diagnostic only; not used for conflict resolution) |
| `createdAt` / `updatedAt` | server timestamps, ISO-8601 UTC |

### 0.5 Offline rules (all modules)

1. Write to SQLite first, then queue a frozen request in the outbox. The client generates the id.
2. When flushing:
   - `201` or `200` with `Idempotent-Replay` means done;
   - `409 Sync version conflict` means record a conflict using `record`;
   - `404`, or `410` on a create replay, means drop the local row and outbox item and surface it to the user;
   - `400` means a permanent failure, so show it and do not retry;
   - `401` means refresh the token and retry;
   - `5xx` and network errors mean retry with backoff.
3. Pull with `GET /api/v1/sync/changes?cursor=<n>&limit=<1..500>` until `hasMore=false`. Apply `UPSERT` payloads and `DELETE` tombstones. Store `nextCursor` durably. When `fullResyncRequired=true`, reset the cursor to 0 and keep pending outbox items.

---

## 1. Module 1: Vehicle Management (M1)

**Status:** implemented (Phase 3–4, plus the Phase 5 additions marked **[P5]**). Contract published 2026-12-09.

**Routes.** The resource already exists, so Phase 5 does **not** add `PUT`. Updates are partial `PATCH`, the Phase 4 convention that the frontend outbox already uses (`VEHICLE_PATCH`).

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/vehicles[?status=ACTIVE\|ARCHIVED]` | list the caller's live vehicles **[P5: `status` filter]** |
| `GET` | `/api/v1/vehicles/{vehicleId}` | vehicle detail |
| `POST` | `/api/v1/vehicles` | create (idempotent with a client id) |
| `PATCH` | `/api/v1/vehicles/{vehicleId}` | partial update, archive/restore, set default |
| `DELETE` | `/api/v1/vehicles/{vehicleId}?expectedSyncVersion={n}` | soft delete (tombstone) |
| `GET` | `/api/v1/battery-specs`, `/api/v1/battery-specs/{specId}` | public catalogue for choosing `batterySpecId` (no token) |

### 1.1 Vehicle object (`VehicleResponse`)

```json
{
  "id": "0266fe1d-d3c8-4cb2-8063-3d7f9b6e0e48",
  "batterySpecId": "9f6a…",
  "nickname": "Daily Nexon",
  "registrationNumber": "KL01AD4242",
  "vin": null,
  "telemetryCapability": "NONE",
  "telemetryProvider": null,
  "minReserveSocPct": 18.00,
  "targetChargeSocPct": 80.00,
  "defaultVehicle": true,
  "vehicleStatus": "ACTIVE",
  "syncVersion": 1,
  "changeSeq": 2,
  "clientUpdatedAt": "2026-12-08T18:19:08.000Z",
  "createdAt": "2026-12-08T18:20:36.512Z",
  "updatedAt": "2026-12-08T18:20:36.512Z"
}
```

| Field | Type | Rules |
|---|---|---|
| `batterySpecId` | UUID | must reference a catalogue spec (`/api/v1/battery-specs`). Capacity, range and connector data come from the spec, not the vehicle |
| `nickname` | string 1–80 | trimmed; not blank |
| `registrationNumber` | string ≤ 20, nullable | trimmed, upper-cased; `""` on PATCH clears it |
| `vin` | string ≤ 32, letters and digits only, nullable | upper-cased; **unique per owner** (another owner may use the same VIN; its existence is never revealed) |
| `telemetryCapability` | `NONE` \| `OBD_BLE` \| `OEM_CLOUD_API` \| `HYBRID` | default `NONE` |
| `telemetryProvider` | string ≤ 60, nullable | must be empty when capability is `NONE` |
| `minReserveSocPct` | decimal 0.00–50.00 | default 15.00 |
| `targetChargeSocPct` | decimal 50.00–100.00 | default 80.00 |
| `defaultVehicle` | boolean | at most one default per user (DB-enforced). The first vehicle created becomes the default |
| `vehicleStatus` | `ACTIVE` \| `ARCHIVED` | created `ACTIVE`. **[P5] An archived vehicle is never the default** |

### 1.2 `GET /api/v1/vehicles`

- **Auth:** required.
- **Query:**
  - `status` (optional) is `ACTIVE` or `ARCHIVED` **[P5]**. Without it, all live vehicles are returned. Deleted vehicles are never listed.
  - An unknown `status` returns 400.
- **200:** `VehicleResponse[]`, oldest first. **Not paginated:** a user has few vehicles.
- **Errors:** 401, 403.
- **Recommended frontend use:**
  - main list: `?status=ACTIVE`;
  - "Archived" section: `?status=ARCHIVED`;
  - the offline copy comes from the sync feed, not this list.

```ts
const active = await api.get<VehicleResponse[]>('/api/v1/vehicles', { params: { status: 'ACTIVE' } });
```

### 1.3 `GET /api/v1/vehicles/{vehicleId}`

- **200:** `VehicleResponse`.
- **Errors:**
  - 400 (`vehicleId` is not a UUID);
  - 401, 403;
  - 404 (missing, deleted, or another user's).

### 1.4 `POST /api/v1/vehicles`

Request (`CreateVehicleRequest`):

```json
{
  "id": "0266fe1d-d3c8-4cb2-8063-3d7f9b6e0e48",
  "batterySpecId": "9f6a…",
  "nickname": "Daily Nexon",
  "registrationNumber": "KL01AD4242",
  "vin": null,
  "telemetryCapability": "NONE",
  "telemetryProvider": null,
  "minReserveSocPct": 18,
  "targetChargeSocPct": 80,
  "defaultVehicle": false,
  "clientUpdatedAt": "2026-12-08T18:19:08.000Z"
}
```

`id` is optional but **required for offline-first clients**. Only `batterySpecId` and `nickname` are mandatory.

| Result | Status | Body |
|---|---|---|
| created | **201** + `Location: /api/v1/vehicles/{id}` | `VehicleResponse` (`syncVersion` 1) |
| same `id` and **same payload** as an earlier create (retry) | **200** + `Idempotent-Replay: true` | the existing `VehicleResponse` |
| same `id`, different payload; or the `id` belongs to another user | **409** `Conflict` | generic; nothing revealed |
| same `id`, but that vehicle was deleted meanwhile | **410** `Resource deleted` | — |
| validation (blank nickname, bad VIN, SoC out of range, unknown spec, provider with `NONE`) | **400** | `errors[]` |
| VIN already on another of **your** vehicles | **409** `Conflict` | — |

The payload fingerprint covers every request field, after the same normalisation the server applies. The outbox must therefore replay the **frozen** original body, never a re-serialised local row.

`defaultVehicle: true` moves the default from the previous vehicle. That bumps the previous vehicle's `syncVersion`, and the client learns about it from the sync feed.

```ts
await api.post<VehicleResponse>('/api/v1/vehicles', frozenBody); // 201, or 200 with Idempotent-Replay
```

### 1.5 `PATCH /api/v1/vehicles/{vehicleId}`

**Request (`UpdateVehicleRequest`).** Every field except `expectedSyncVersion` is optional. `null` or absent means unchanged. `""` clears `registrationNumber`, `vin` and `telemetryProvider`.

```json
{ "expectedSyncVersion": 3, "nickname": "Weekend car", "vehicleStatus": "ARCHIVED" }
```

**Additional rules:**
- `expectedSyncVersion` is **required**, ≥ 1, and must equal the current `syncVersion`. Otherwise the response is **409 `Sync version conflict`** with `record` = the current server copy.
- `nickname`, if present, must not be blank. The other field limits are as in §1.1.
- **[P5] Archiving** (`"vehicleStatus": "ARCHIVED"`):
  - clears `defaultVehicle`;
  - **no other vehicle is promoted**, so the user may have no default until they pick one.
- **[P5] Restoring** (`"vehicleStatus": "ACTIVE"`) does not make the vehicle the default.
- **[P5]** `"defaultVehicle": true` on an archived vehicle, or in the same request that archives it, returns **400** with `errors[0].field = "defaultVehicle"`. Nothing is changed.
- `"defaultVehicle": true` on an active vehicle moves the default to it (the previous default's `syncVersion` +1). `"defaultVehicle": false` clears it.

**Results:**
- **200:** the updated `VehicleResponse`, with `syncVersion` +1.
- **Errors:** 400, 401, 403, 404, 409 (sync version or VIN).

```ts
await api.patch<VehicleResponse>(`/api/v1/vehicles/${id}`, { expectedSyncVersion: v.syncVersion, vehicleStatus: 'ARCHIVED' });
```

### 1.6 `DELETE /api/v1/vehicles/{vehicleId}?expectedSyncVersion={n}`

- **Soft delete.** The row becomes a tombstone (`deletedAt` set, `defaultVehicle` false, `syncVersion` +1). The feed emits a `VEHICLE DELETE` change, and every later `GET` returns 404.
- **Journeys, charging sessions and battery records** that reference the vehicle are kept.
- **204:** no body.
- **Errors:**
  - 400 (missing `expectedSyncVersion`);
  - 401, 403;
  - 404 (already deleted, missing, or another user's);
  - 409 `Sync version conflict` (with `record`).
- **Archive or delete?** Use **archive** for "no longer in use, keep history visible". Use **delete** only for records created by mistake.

### 1.7 Ownership, isolation and security

- Every lookup is scoped to the token's `sub`. Another user's vehicle gives **404** on `GET`, `PATCH` and `DELETE`, and never appears in a list or in the sync feed.
- VIN uniqueness is per owner. A VIN used by another account is neither revealed nor blocking.
- VIN is personal data: never log it client-side.

### 1.8 Offline synchronisation behaviour

| Local action | Outbox operation | Request | On success |
|---|---|---|---|
| add vehicle | `VEHICLE_CREATE` | `POST /api/v1/vehicles` with client `id` | mark synced. Feed `VEHICLE UPSERT` brings the server copy (`syncVersion`, `changeSeq`) |
| edit / archive / restore / set default | `VEHICLE_PATCH` | `PATCH …/{id}` with the `expectedSyncVersion` known when queued | replace the local row with the response |
| delete | `VEHICLE_DELETE` | `DELETE …/{id}?expectedSyncVersion=n` | remove the local row. Feed `VEHICLE DELETE` tombstone |

**Ordering and conflicts:**
- Queue a `PATCH` or `DELETE` for a vehicle whose `CREATE` is still pending **behind** that create. The Phase 4 engine flushes in FIFO order.
- On **409**, keep the local edit as a `sync_conflicts` row with `record`. The user chooses "keep server" or "re-apply mine"; re-applying sends a new `PATCH` with the server's `syncVersion`.
- A **400 on archive + default** cannot happen if the UI disables "Make default" for archived vehicles. If it does happen, it is a permanent failure.

**Duplicate safety.** Retrying `VEHICLE_CREATE` after a lost response returns **200 + `Idempotent-Replay`**, never a second row. This was verified on Android in Phase 4 (log `95_android_reconnect_sync.log`: 1 row, 1 distinct id after repeated syncs).

### 1.9 Decisions for Krishna (please confirm or change)

1. **Archived vehicles in new journeys and charging sessions.** The backend does not block them, because an offline-queued journey may legitimately sync after the vehicle was archived. **Proposal:** the frontend hides archived vehicles from pickers and keeps them in history.
2. **No automatic default promotion** after archiving or deleting the default. **Proposal:** the vehicle list shows a "Choose a default vehicle" prompt when active vehicles exist but none is the default.
3. **No `PUT`.** `PATCH` stays the update verb (Phase 4 convention; the outbox already uses `VEHICLE_PATCH`).

---

## 2. Modules 2–6: current endpoint inventory (contracts follow in M2–M6)

These endpoints already exist and are covered by backend tests. Their Phase 5 contracts, with any additions, will be published at the start of each milestone.

| Module | Existing endpoints | Phase 5 additions expected (to be specified) |
|---|---|---|
| M2 Battery health and energy | `POST /api/v1/battery-records` (batch ≤ 500), `GET /api/v1/battery-records`, `GET /api/v1/battery-records/latest`, `GET /api/v1/battery-records/{recordId}` | insight summaries and history (efficiency Wh/km, trends) with measured, user-entered and estimated labelling |
| M3 Journey planning | `GET`, `POST /api/v1/journeys`; `GET`, `PATCH`, `DELETE /api/v1/journeys/{journeyId}`; routes: `GET`, `POST /api/v1/journeys/{journeyId}/routes`, `GET …/routes/{routeId}`, `POST …/routes/{routeId}/select` | energy-estimate labelling; no paid routing provider |
| M4 Charging station discovery | public `GET /api/v1/stations?minLat&maxLat&minLon&maxLon[&connectorType][&minPowerKw][&limit]` (bounding box; connector and power filters already exist), `GET /api/v1/stations/{stationId}` | static data versus live availability labelling; any further filters agreed with Krishna |
| M5 Charging sessions | `GET`, `POST /api/v1/charging-sessions`; `GET`, `PATCH`, `DELETE /api/v1/charging-sessions/{sessionId}` | lifecycle (start → complete) contract; duplicate-submission rules |
| M6 Notifications and reminders | none | preferences and reminders resources. **New tables, so a migration proposal goes to Krishna for review first** |
| Shared | `GET`, `PATCH`, `DELETE /api/v1/me`; `GET /api/v1/sync/changes`; `GET /api/v1/health` | — |
