# EVORA Phase 5: API Contracts

| | |
|---|---|
| Owner | Karteya (backend). Reviewer and approver: Krishna |
| Baseline | `main` @ `216aada` (code), Flyway V8 |
| Status | **M1–M5 (vehicles, battery insights, journey planning, station discovery, charging sessions): published for review. M6 (notifications and reminders): PROPOSED, blocked on V9 migration approval** |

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

## 2. Modules 2–6: current endpoint inventory (M2 in §3, M3 in §4, M4 in §5, M5 in §6, M6 proposed in §7)

These endpoints already exist and are covered by backend tests. Their Phase 5 contracts, with any additions, will be published at the start of each milestone.

| Module | Existing endpoints | Phase 5 additions expected (to be specified) |
|---|---|---|
| M2 Battery health and energy | `POST /api/v1/battery-records` (batch ≤ 500), `GET /api/v1/battery-records`, `GET /api/v1/battery-records/latest`, `GET /api/v1/battery-records/{recordId}` | **published in §3:** `GET /api/v1/battery-insights`, `GET /api/v1/battery-insights/history` |
| M3 Journey planning | `GET`, `POST /api/v1/journeys`; `GET`, `PATCH`, `DELETE /api/v1/journeys/{journeyId}`; routes: `GET`, `POST /api/v1/journeys/{journeyId}/routes`, `GET …/routes/{routeId}`, `POST …/routes/{routeId}/select` | **published in §4:** `POST /api/v1/journey-estimates`; lifecycle and route rules restated |
| M4 Charging station discovery | public `GET /api/v1/stations?minLat&maxLat&minLon&maxLon[&connectorType][&minPowerKw][&limit]` (bounding box; connector and power filters already exist), `GET /api/v1/stations/{stationId}` | **published in §5:** `GET /api/v1/stations/nearby`; availability labelling rules |
| M5 Charging sessions | `GET`, `POST /api/v1/charging-sessions`; `GET`, `PATCH`, `DELETE /api/v1/charging-sessions/{sessionId}` | **published in §6:** lifecycle restated; one session in progress per vehicle; SoC rule; `GET /api/v1/charging-sessions/summary` |
| M6 Notifications and reminders | none | **proposed in §7** (needs V9; not applied): `/api/v1/reminders`, preference fields on `/api/v1/me` |
| Shared | `GET`, `PATCH`, `DELETE /api/v1/me`; `GET /api/v1/sync/changes`; `GET /api/v1/health` | — |

---

## 3. Module 2: Battery Health and Energy Insights (M2)

**Status:** implemented on `feature/phase5-backend`. Contract published 2026-12-09.

**No migration.** Insights are calculated on each request from the existing `battery_consumption_records` table (V5) and the catalogue spec. Nothing is stored, so there is nothing to sync and no outbox operation.

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/battery-records` | upload readings (unchanged from Phase 4; batch ≤ 500, idempotent per reading id) |
| `GET` | `/api/v1/battery-records?vehicleId&from&to&limit` | raw readings (unchanged) |
| `GET` | `/api/v1/battery-records/latest?vehicleId` | last reading (unchanged) |
| `GET` | `/api/v1/battery-insights?vehicleId[&from][&to]` | **[P5]** summary for one vehicle |
| `GET` | `/api/v1/battery-insights/history?vehicleId[&from][&to][&bucket=DAY\|WEEK\|MONTH]` | **[P5]** the same aggregates per calendar bucket |

### 3.1 Honesty rules

These rules are the main point of the module. The app must keep them visible in the UI.

1. **Every figure carries a `provenance`:**

   | `provenance` | Meaning | Comes from |
   |---|---|---|
   | `MEASURED` | reported by the vehicle | readings with `dataSource` `TELEMETRY_OBD` or `TELEMETRY_OEM` |
   | `USER_ENTERED` | typed in by the driver | `dataSource` `MANUAL` |
   | `ESTIMATED` | calculated by the app, not observed | `dataSource` `ESTIMATED` |
   | `CATALOGUE` | a published specification value, not data about this vehicle | the battery spec |

2. **The weakest contributor wins.** A figure built from several readings takes the weakest provenance among them, in the order `ESTIMATED` < `USER_ENTERED` < `MEASURED`. For example, one estimated reading makes the whole efficiency figure `ESTIMATED`.
3. **State of health is never estimated.** `stateOfHealth` is the most recent reading that carries `sohPct`. If no reading does, it is `null`. The server does not derive SoH from capacity, age or mileage.
4. **No guessing.** Efficiency is `null` with an `unavailableReason` when the readings cannot support it. It is never back-filled from the catalogue figure.
5. **Catalogue figures stay labelled.** `spec.catalogueEfficiencyWhPerKm` is the manufacturer or catalogue figure. It is shown for comparison only and is never presented as the vehicle's own efficiency.

### 3.2 Time window

- The window is half-open, `[from, to)`, with ISO-8601 instants such as `2026-12-01T00:00:00Z`.
- **Defaults:** `to` = now + 5 minutes (clock-skew allowance, the same as battery-records); `from` = `to` − 30 days.
- **Maximum length:** 366 days.
- **Errors:**
  - `from` ≥ `to` → 400 on field `to`;
  - window longer than 366 days → 400 on field `from`.

### 3.3 `GET /api/v1/battery-insights?vehicleId=…`

```json
{
  "vehicleId": "3f1c…",
  "from": "2026-11-09T10:00:00Z",
  "to": "2026-12-09T10:05:00Z",
  "spec": {
    "batterySpecId": "9a2e…",
    "usableCapacityKwh": 40.5,
    "catalogueEfficiencyWhPerKm": 140.0,
    "provenance": "CATALOGUE"
  },
  "latestReading": {
    "recordId": "c71d…", "recordedAt": "2026-12-09T09:12:00Z",
    "socPct": 70.0, "dataSource": "MANUAL", "provenance": "USER_ENTERED"
  },
  "stateOfHealth": {
    "recordId": "b10a…", "recordedAt": "2026-12-08T18:30:00Z",
    "sohPct": 96.2, "dataSource": "TELEMETRY_OBD", "provenance": "MEASURED"
  },
  "window": {
    "readingCount": 3,
    "readingsBySource": { "TELEMETRY_OBD": 1, "TELEMETRY_OEM": 1, "ESTIMATED": 0, "MANUAL": 1 },
    "minSocPct": 70.0, "maxSocPct": 90.0, "avgSocPct": 80.00,
    "efficiency": {
      "whPerKm": 150.0,
      "provenance": "MEASURED",
      "contributingReadings": 2,
      "distanceKm": 20.000,
      "energyKwh": 3.000,
      "vsCataloguePct": 7.1,
      "basis": "sum(energyConsumedKwh) x 1000 / sum(distanceDeltaKm) over readings that carry both values",
      "unavailableReason": null
    }
  }
}
```

| Field | Rule |
|---|---|
| `spec` | the vehicle's battery spec. `usableCapacityKwh` and `catalogueEfficiencyWhPerKm` may be `null` where the catalogue has no figure |
| `latestReading` | the latest reading **at any time**, not limited to the window. `null` when the vehicle has no readings |
| `stateOfHealth` | the latest reading with `sohPct`, at any time. `null` when there is none |
| `window.readingCount`, `readingsBySource` | readings in the window; every source is present, with 0 where there are none |
| `window.min/max/avgSocPct` | over the window's readings. `null` when there are none. `avgSocPct` is rounded to 2 decimals |
| `efficiency.whPerKm` | `sum(energyConsumedKwh) × 1000 / sum(distanceDeltaKm)` over the window's readings that carry **both** values, rounded to 1 decimal |
| `efficiency.vsCataloguePct` | `(whPerKm − catalogue) / catalogue × 100`, 1 decimal. Positive means the vehicle uses more energy per km than the catalogue figure. `null` when either value is missing |
| `efficiency.unavailableReason` | `NO_ENERGY_AND_DISTANCE_READINGS` (no reading in the window has both values) or `DISTANCE_BELOW_MINIMUM` (they add up to less than 1 km). When it is set, `whPerKm`, `provenance` and `vsCataloguePct` are `null`, while `contributingReadings`, `distanceKm` and `energyKwh` still show what was found |

### 3.4 `GET /api/v1/battery-insights/history?vehicleId=…&bucket=DAY`

```json
{
  "vehicleId": "3f1c…",
  "from": "2026-03-01T00:00:00Z",
  "to": "2026-04-01T00:00:00Z",
  "bucket": "DAY",
  "timezone": "Asia/Kolkata",
  "buckets": [
    {
      "bucketStart": "2026-03-11",
      "readingCount": 2,
      "minSocPct": 70.0, "maxSocPct": 80.0, "avgSocPct": 75.00,
      "efficiency": { "whPerKm": 150.0, "provenance": "MEASURED", "contributingReadings": 1, "…": "…" },
      "latestSohPct": 96.5
    }
  ]
}
```

- **Bucket size:** `bucket` defaults to `DAY`. Any value other than `DAY`, `WEEK` or `MONTH` → 400.
- **Time zone:** buckets are calendar periods in the caller's **profile time zone** (`GET /api/v1/me` → `timezone`; default `Asia/Kolkata`), which the response echoes. For example, 20:00 UTC on 10 March falls in the 11 March bucket in Asia/Kolkata and in the 10 March bucket in America/New_York.
- **Bucket start:** `bucketStart` is the bucket's first local date. Weeks start on Monday (ISO).
- **Empty buckets:** buckets without readings are **omitted**. The client fills the gaps when it draws a continuous chart.
- **`latestSohPct`:** the last SoH value recorded in the bucket, or `null`. Each bucket's `efficiency` follows the rules in §3.3.

### 3.5 Errors, ownership and security

| Case | Response |
|---|---|
| no or invalid token | 401 with `WWW-Authenticate: Bearer` |
| `vehicleId` missing or not a UUID | 400 |
| vehicle belongs to someone else, does not exist, or is soft-deleted | 404 (the same response, so a vehicle's existence is not disclosed) |
| invalid window or bucket | 400, see §3.2 and §3.4 |
| deleted account | 403 "Account deleted" (global rule) |

Archived vehicles still have insights: archiving hides a vehicle from the active list but keeps its history.

### 3.6 Offline behaviour

The insights are a read-only, online view.
- The server only sees readings that have synced: readings still in the outbox (`BATTERY_RECORDS_CREATE`) are not counted.
- The app should cache the last response, show it offline with its `to` time ("as of …"), and refresh after the outbox drains.
- The app may also compute a provisional local figure from `local_battery_records`, but must label it as provisional and use the same formulas and provenance rules.

### 3.7 Decisions for Krishna (please confirm or change)

1. **Minimum distance for efficiency: 1 km.** Below it, rounding in the readings dominates.
2. **Default window: 30 days.** Maximum: 366 days.
3. **Empty history buckets are omitted** rather than returned as zero rows.
4. **No server-side SoH estimation.** If an estimated SoH is ever wanted, it needs its own clearly labelled field and model, and is out of Phase 5 scope.

---

## 4. Module 3: Journey Planning (M3)

**Status:** journeys and routes were implemented in Phases 3–4. Phase 5 adds an energy-estimate endpoint (**[P5]**). The contract was published on 2026-12-09.

**Not in scope.** EVORA calls no external routing, traffic, map or charger-availability service: no paid provider, and no free provider that has not been approved. The server never claims to know road geometry, traffic, elevation, weather or live charger availability.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/journeys` | the caller's live journeys |
| `POST` | `/api/v1/journeys` | plan a journey (idempotent with a client id) |
| `GET`, `PATCH`, `DELETE` | `/api/v1/journeys/{journeyId}` | detail, plan or status change (`expectedSyncVersion`), soft delete |
| `GET`, `POST` | `/api/v1/journeys/{journeyId}/routes` | route snapshots; `POST` is idempotent with a client id |
| `GET` | `/api/v1/journeys/{journeyId}/routes/{routeId}` | route detail |
| `POST` | `/api/v1/journeys/{journeyId}/routes/{routeId}/select` | make this the selected route (at most one per journey) |
| `POST` | `/api/v1/journey-estimates` | **[P5]** energy estimate for a trip; nothing is stored |

### 4.1 Existing rules (restated from the code; unchanged)

- **Vehicle:** must be one of the caller's live vehicles, otherwise 400 on `vehicleId` with "does not reference one of your vehicles". The same response is returned for a missing, deleted or foreign vehicle.
- **`targetArrivalSocPct`:** defaults to the vehicle's `minReserveSocPct`. A lower value is kept as given and flagged with `targetBelowReserveWarning = true` (Phase 4 contract).
- **Plan fields** (origin, destination, vehicle, SoC): can change only while the journey is `PLANNED`.
- **Status transitions.** Anything else is a 400 on `journeyStatus`:

  | From | Allowed to |
  |---|---|
  | `PLANNED` | `ACTIVE`, `CANCELLED` |
  | `ACTIVE` | `PAUSED`, `COMPLETED`, `CANCELLED`, `RECOVERED_OFFLINE` |
  | `PAUSED` | `ACTIVE`, `COMPLETED`, `CANCELLED`, `RECOVERED_OFFLINE` |
  | `RECOVERED_OFFLINE` | `ACTIVE`, `PAUSED`, `COMPLETED`, `CANCELLED` |
  | `COMPLETED`, `CANCELLED` | (final) |

  `ACTIVE` sets `actualStartedAt` and `COMPLETED` sets `actualCompletedAt` when they are missing. `actualCompletedAt` cannot be before `actualStartedAt`.
- **Routes:**
  - `routeVersion` is assigned by the server.
  - The first route, or one created with `selected: true`, becomes the selected route.
  - Routes cannot be added or selected on a `COMPLETED` or `CANCELLED` journey.
  - `waypointsSummary` must follow schema v1 (Phase 4 contract) and is at most 64 KiB.
- **Route labels:** every route carries a `routeSource` (`ONLINE_PLANNER`, `OFFLINE_CACHE`, `AGENTIC_REROUTE`, `MANUAL`) and a `confidenceLevel` (`HIGH`, `MEDIUM`, `LOW`). The client must set these honestly. A route whose numbers come from `/journey-estimates` should carry that response's `confidenceLevel`.

### 4.2 `POST /api/v1/journey-estimates` [P5]

The calculation is deterministic and uses only the formulas below, so the app can repeat it offline and get the same numbers.

**Request**

```json
{
  "vehicleId": "3f1c…",
  "originLatitude": 13.0827, "originLongitude": 80.2707,
  "destinationLatitude": 11.9416, "destinationLongitude": 79.8083,
  "initialSocPct": 88,
  "targetArrivalSocPct": null,
  "roadDistanceKm": 151.2
}
```

| Field | Rule |
|---|---|
| `vehicleId` | required; one of the caller's live vehicles, otherwise 400 on `vehicleId` (as for journeys) |
| coordinates | required; latitude −90 to 90, longitude −180 to 180 |
| `initialSocPct` | required; 0–100, 2 decimals |
| `targetArrivalSocPct` | optional; 0–100. Defaults to the vehicle's `minReserveSocPct` |
| `roadDistanceKm` | optional; 0–20000. Use it when the road distance is known (entered by the user, or from an approved free planner). It cannot be shorter than the straight-line distance (1 % tolerance), otherwise 400 |

**Response** (200; for the example above, catalogue efficiency 140 Wh/km, usable 40.5 kWh)

```json
{
  "vehicleId": "3f1c…",
  "provenance": "ESTIMATED",
  "confidenceLevel": "MEDIUM",
  "distance": { "km": 151.200, "basis": "ROAD_DISTANCE_PROVIDED", "straightLineKm": 136.452, "detourFactor": null },
  "efficiency": { "whPerKm": 140.000, "source": "CATALOGUE", "provenance": "CATALOGUE",
                  "observedDistanceKm": null, "observedWindowDays": 90 },
  "capacity": { "kwh": 40.500, "basis": "USABLE", "provenance": "CATALOGUE" },
  "initialSocPct": 88, "targetArrivalSocPct": 15.00,
  "energyKwh": 21.168,
  "arrivalSocPct": 35.73,
  "chargingNeeded": false,
  "minimumChargingStops": 0,
  "chargingStopBasis": "ceil(energy still needed after using the battery down to the arrival target / energy added per stop charging from the reserve to the charge target)",
  "drivingMinutes": 182,
  "assumedAverageSpeedKmh": 50,
  "limitations": ["NO_LIVE_TRAFFIC", "NO_ELEVATION", "NO_WEATHER", "NO_CHARGER_AVAILABILITY", "DRIVING_TIME_EXCLUDES_CHARGING"],
  "unavailableReason": null
}
```

**Formulas.** These are the exact rules; the offline client implementation must match them.

| Quantity | Rule |
|---|---|
| `straightLineKm` | haversine, Earth radius 6371.0088 km, 3 decimals (half-up) |
| `distance.km` | `roadDistanceKm` when given (`basis = ROAD_DISTANCE_PROVIDED`). Otherwise `straightLineKm × 1.30` (`STRAIGHT_LINE_WITH_DETOUR_FACTOR`), which also adds `NO_ROUTE_GEOMETRY` at the start of `limitations` |
| `efficiency` | the vehicle's **own** Wh/km (`source = OBSERVED`, `provenance = MEASURED`) when its readings from the last 90 days are **all telemetry** (M2 provenance `MEASURED`) and cover ≥ 50 km. Otherwise the catalogue figure (`CATALOGUE`). User-entered and app-estimated readings are never used, so an estimate is never built on another estimate |
| `capacity` | the usable capacity (`USABLE`); the nominal capacity (`NOMINAL`) only when the catalogue publishes no usable figure |
| `energyKwh` | `distance.km × efficiency.whPerKm / 1000`, 3 decimals |
| `arrivalSocPct` | `initialSocPct − round(energyKwh × 100 / capacity.kwh, 2)`. **It can be negative**, meaning the battery would run out before arrival |
| `chargingNeeded` | `arrivalSocPct < targetArrivalSocPct` |
| `minimumChargingStops` | 0 when no charging is needed. Otherwise `max(1, ceil((energyKwh − max(0, initial − target) × capacity / 100) / ((targetChargeSocPct − minReserveSocPct) × capacity / 100)))`, using the vehicle's own reserve and charge target. It is a **lower bound** (real stops depend on where chargers are). `null` if the vehicle's charge target is not above its reserve |
| `drivingMinutes` | `ceil(distance.km × 60 / 50)`: an **assumed** average of 50 km/h, driving only, without charging time |
| `confidenceLevel` | `HIGH` = road distance given **and** observed efficiency. `MEDIUM` = one of the two. `LOW` = neither, or no efficiency figure at all |
| `provenance` | always `ESTIMATED` |

**No efficiency figure.** When there is no observed efficiency and the catalogue has none either:
- the response is 200 with `unavailableReason = "NO_EFFICIENCY_DATA"`;
- `efficiency`, `energyKwh`, `arrivalSocPct`, `chargingNeeded` and `minimumChargingStops` are `null`;
- distance and driving time are still returned.

**Errors.** 400 with `errors[].field` for validation, a foreign vehicle, or a road distance shorter than the straight line. 401 without a token.

### 4.3 Offline behaviour

- Journeys and routes keep their Phase 4 offline-first rules: client ids, outbox, idempotent replay, and 409 on a stale version.
- Estimates are a calculation. Offline, the app computes the same formulas locally:
  - inputs: the catalogue spec from the local battery-spec cache, and the vehicle's reserve and charge target;
  - result: a `LOW` or `MEDIUM` confidence estimate based on the catalogue;
  - label: "Estimated offline".
- A route saved offline must use these computed values. **It must never use fixed placeholder numbers** (see the M3 frontend guide).

### 4.4 Decisions for Krishna (please confirm or change)

1. **Detour factor 1.30** when no road distance is known. Typical road-to-straight-line ratios are about 1.2–1.4; the factor is always labelled.
2. **Assumed average speed 50 km/h** for `drivingMinutes`. It is labelled and excludes charging time.
3. **Observed efficiency:** used only from all-telemetry readings covering ≥ 50 km in the last 90 days.
4. **Foreign vehicle → 400 on `vehicleId`**, not 404. This matches journey and session creation, where the vehicle is a body field.
5. **No routing provider in Phase 5.** If road geometry is wanted later, a free, self-hostable option (for example OSRM on OpenStreetMap data) needs a separate approval; it is out of Phase 5 scope.

---

## 5. Module 4: Charging Station Discovery (M4)

**Status:** the catalogue and its search were implemented in Phases 3–4. Phase 5 adds a radius search (**[P5]**). The contract was published on 2026-12-09.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/stations?minLat&maxLat&minLon&maxLon[&connectorType][&minPowerKw][&limit]` | bounding-box search (box at most 2° × 2°; `limit` 1–200, default 100), ordered by name then id |
| `GET` | `/api/v1/stations/nearby?latitude&longitude[&radiusKm][&connectorType][&minPowerKw][&limit]` | **[P5]** stations within a radius, nearest first |
| `GET` | `/api/v1/stations/{stationId}` | detail with all connectors |

**Public catalogue.** All three routes:
- need no token; an `Authorization` header is ignored, even an invalid one;
- send `Cache-Control: public, max-age=60`;
- share the per-IP public-catalogue rate limit (default 60 requests per minute, burst 20).

A station is returned by a search only if it has at least one connector that matches the filters. The result still lists **all** of its connectors.

### 5.1 `GET /api/v1/stations/nearby` [P5]

| Parameter | Rule |
|---|---|
| `latitude`, `longitude` | required; −90 to 90 and −180 to 180, otherwise 400 on that field |
| `radiusKm` | optional; greater than 0 and at most 100, default 25, otherwise 400 on `radiusKm` |
| `connectorType` | optional; one `ConnectorType` value |
| `minPowerKw` | optional; ≥ 0 |
| `limit` | optional; 1–200, default 50 |

```json
{
  "latitude": 12.98, "longitude": 77.60, "radiusKm": 25,
  "distanceBasis": "STRAIGHT_LINE",
  "stations": [
    { "distanceKm": 1.104, "station": { "id": "…", "name": "…", "connectors": [ … ], "…": "…" } }
  ],
  "truncated": false
}
```

- `distanceKm` is the **great-circle (straight-line)** distance in km, 3 decimals, using the same haversine and Earth radius as the journey estimate. It is not a driving distance. `distanceBasis` is always `STRAIGHT_LINE` so the app can say so.
- Results are ordered nearest first, then by id. `truncated = true` when more stations matched than `limit`. The nearest ones are always the ones returned.
- The radius is a true circle. A candidate box (clamped at the poles and at ±180° longitude) is used only to narrow the search.
- Stations in every `operationalStatus` are returned, so the app can show "Under maintenance" and similar states rather than hide them.

### 5.2 Availability honesty rules

Each station has `availabilitySource` and `lastStatusSyncedAt`. Each connector has `availabilityStatus` (`AVAILABLE`, `OCCUPIED`, `OUT_OF_ORDER`, `RESERVED`, `UNKNOWN`), `statusSource` (`LIVE_TELEMETRY`, `CACHED_FEED`, `COMMUNITY_REPORTED`, `ESTIMATED`) and `lastStatusSyncedAt`.

1. **Calling a status "live".** A connector status may be presented as live only when **both** hold:
   - `statusSource = LIVE_TELEMETRY`;
   - `lastStatusSyncedAt` is less than 5 minutes old, measured on the device clock at display time. This matches the frontend's `fresh` tier.
2. **Everything else is a past report.** Show it as "Last reported {status} · {age} ago · {source}". With no `lastStatusSyncedAt`, say "Status time unknown".
3. **`ESTIMATED`** statuses are labelled "Estimated", and `UNKNOWN` is shown as unknown, never as available.
4. **Current reality:** EVORA has **no live availability feed** and no station importer. No code in the repository writes `LIVE_TELEMETRY`, so today **no status qualifies as live**. Statuses are whatever was loaded into the catalogue.
5. **Static fields are catalogue data:** name, address, operator, connectors, power and tariff. The app shows them as listed, using "Not listed" for missing values. **It never substitutes a made-up value** (see P5-N02).

### 5.3 Catalogue data source (decision needed)

The repository has **no station seed migration and no importer**. A database has whatever stations were loaded by hand, and the E2E harness inserts one test-only station. Discovery is only as useful as that data.

Options for Krishna (no option is implemented):
- **(a)** A curated CSV/JSON loaded by a reviewed, additive data migration or an admin script.
- **(b)** A free open dataset such as Open Charge Map (CC BY-SA 4.0; attribution required; API key). This is a new external service, so it **needs explicit approval** under the Phase 5 rules.
- **(c)** Defer to Phase 6.

Until a source is decided, M4 is complete on the API side, but demonstrations depend on manually loaded data.

### 5.4 Offline behaviour

The frontend already caches station search results in SQLite (`catalogRepository.ts`) and computes freshness tiers (`fresh` < 5 min, `recent` < 60 min, otherwise `stale`).

Offline, show cached stations with:
- "catalogue synced {age} ago";
- the availability rules above;
- distances computed locally with the same haversine formula, labelled as straight-line.

### 5.5 Decisions for Krishna (please confirm or change)

1. **Nearby defaults:** radius 25 km (maximum 100 km); limit 50 (maximum 200).
2. **Live threshold:** `LIVE_TELEMETRY` and less than 5 minutes old, the same as the frontend's `fresh` tier.
3. **Station data source:** (a), (b) with approval, or (c); see §5.3.
4. **All operational states returned** by search; the app shows the state.

---

## 6. Module 5: Charging Session Management (M5)

**Status:** sessions were implemented in Phases 3–4. Phase 5 adds two rules and a summary (**[P5]**). The contract was published on 2026-12-09.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/charging-sessions[?journeyId]` | the caller's live sessions |
| `POST` | `/api/v1/charging-sessions` | start, plan or log a session (idempotent with a client id) |
| `GET`, `PATCH`, `DELETE` | `/api/v1/charging-sessions/{sessionId}` | detail, update or status change (`expectedSyncVersion`), soft delete |
| `GET` | `/api/v1/charging-sessions/summary[?vehicleId][&from][&to]` | **[P5]** totals over a window |

### 6.1 Lifecycle (existing; unchanged)

| From | Allowed to |
|---|---|
| `PLANNED` | `IN_PROGRESS`, `ABORTED`, `FAILED` |
| `IN_PROGRESS` | `COMPLETED`, `ABORTED`, `FAILED` |
| `COMPLETED`, `ABORTED`, `FAILED` | (final) |

- **Status on create:** a session can be created directly in any status, for example `COMPLETED` to log a past session with the phone's own `startedAt` and `endedAt`. The default is `PLANNED`.
- **Timestamps:**
  - entering `IN_PROGRESS` sets `startedAt` when it is missing;
  - leaving `IN_PROGRESS` sets `endedAt` when it is missing;
  - `endedAt` cannot be before `startedAt` (400 on `endedAt`).
- **Late corrections:** fields can still be corrected after a session is final (a receipt arriving later). The status cannot change.
- **Location:** `connectorId` requires `stationId` and must belong to that station. `adHocLocationName` is for places outside the catalogue (for example "Home wall box").
- **`dataSource`** is required: `TELEMETRY`, `CPO_RECEIPT`, `MANUAL` or `ESTIMATED`.
- **Duplicate submissions:** a client id makes `POST` idempotent. A replay returns 200 `Idempotent-Replay: true`; a different payload or another user's id returns 409; a deleted id returns 410 (Phase 4 contract §5).

### 6.2 New rules [P5]

1. **One session in progress per vehicle.** A vehicle cannot charge in two places at once. Creating a session, or changing one, so that a vehicle would have two live `IN_PROGRESS` sessions returns:

   ```json
   {
     "type": "https://evora.app/problems/active-session-conflict",
     "title": "Charging session already in progress",
     "status": 409,
     "detail": "This vehicle already has a charging session in progress.",
     "activeSessionId": "…"
   }
   ```

   The rule covers three cases:
   - a create with `sessionStatus: IN_PROGRESS`;
   - a `PATCH` to `IN_PROGRESS`;
   - moving an in-progress session to another vehicle with `vehicleId`.

   Deleted sessions do not count. Other vehicles of the same user are not affected. A replay of the original create still returns 200, not 409. Every session write holds the caller's sync lock, so two concurrent starts cannot both pass. No migration was needed.
2. **Charging never lowers the state of charge.** When both are known, `endSocPct` must be ≥ `startSocPct`, otherwise 400 on `endSocPct`. This applies on create and after every `PATCH`.

### 6.3 `GET /api/v1/charging-sessions/summary` [P5]

**Window.** The window is `[from, to)` on `startedAt`. The rules match battery insights: 30 days by default, at most 366, and `from` ≥ `to` gives 400 on `to`.
- Sessions without a `startedAt` (never started) are not in any window.
- `vehicleId` is optional. When given, it must be one of the caller's live vehicles, otherwise 404.

```json
{
  "vehicleId": null,
  "from": "2026-11-09T10:00:00Z", "to": "2026-12-09T10:05:00Z",
  "sessionsByStatus": { "PLANNED": 0, "IN_PROGRESS": 1, "COMPLETED": 3, "ABORTED": 0, "FAILED": 0 },
  "completed": {
    "sessions": 3,
    "sessionsBySource": { "TELEMETRY": 1, "CPO_RECEIPT": 1, "ESTIMATED": 0, "MANUAL": 1 },
    "energyDeliveredKwh": 35.000, "sessionsWithEnergy": 3, "energyProvenance": "USER_ENTERED",
    "totalCostInr": 510.00, "sessionsWithCost": 2, "costProvenance": "MEASURED",
    "averageCostPerKwhInr": 20.40, "sessionsWithEnergyAndCost": 2
  }
}
```

| Field | Rule |
|---|---|
| `sessionsByStatus` | every status, with 0 where there are none |
| `completed.*` | totals over `COMPLETED` sessions only |
| `energyDeliveredKwh`, `totalCostInr` | sums over the sessions that report the value; `sessionsWithEnergy` and `sessionsWithCost` say how many did. **A missing value is never treated as 0** |
| `averageCostPerKwhInr` | `sum(cost) / sum(energy)` over sessions reporting **both**, 2 decimals; `null` when none do |
| `energyProvenance`, `costProvenance` | the weakest among the contributing sessions, using `TELEMETRY` and `CPO_RECEIPT` → `MEASURED`, `MANUAL` → `USER_ENTERED`, `ESTIMATED` → `ESTIMATED`; `null` when no session reports the value |

Without a token the response is 401.

### 6.4 Offline behaviour

- Sessions keep their Phase 4 offline-first rules: client ids, outbox, replay, and 409 on a stale version.
- **The active-session 409 is permanent for that outbox entry.** The existing client maps a 409 that is not a sync conflict to `CONFLICT_IDEMPOTENCY`, giving `FAILED_PERMANENT`. So the app must prevent the case locally: do not start a second session for a vehicle while the local store has one `IN_PROGRESS`. If it still happens (two devices offline), show the failed item, and the `activeSessionId` from the problem body, so the user can end or delete one.
- The summary is an online view. Cache the last one with "as of {to}" and refresh after the outbox drains.

### 6.5 Decisions for Krishna (please confirm or change)

1. **One session in progress per vehicle** returns 409 `active-session-conflict` rather than a 400.
2. **`CPO_RECEIPT` counts as `MEASURED`**, because the operator meters and bills it.
3. **The summary window is on `startedAt`**, so a never-started session is not counted.
4. **The single-active rule is enforced in the service**, under the per-user lock, not by a partial unique index, so no migration is needed. A database-level guarantee would need a reviewed V9 migration and can be proposed if wanted.

---

## 7. Module 6: Notifications and Reminders (M6): PROPOSED

**Status: PROPOSED. Blocked on two approvals:**
1. **Migration V9** (new `reminders` table, preference columns on `user_profiles`, `REMINDER` added to the feed's entity types). The proposal is at [migrations/V9__reminders_and_notification_preferences.PROPOSED.sql](migrations/V9__reminders_and_notification_preferences.PROPOSED.sql), tested on a disposable database (32/32), with details in [PHASE5_DB_MIGRATION_REPORT.md](PHASE5_DB_MIGRATION_REPORT.md). **It has not been applied anywhere except throwaway test containers.**
2. **The frontend dependency `expo-notifications`**, for local (on-device) notifications. Its use and its permissions need Krishna's approval as a new npm dependency.

Nothing below is live on `feature/phase5-backend`. The endpoints are implemented only after V9 is approved.

**Delivery model.** Notifications are **local**: the app schedules them on the device from synced reminders and preferences.
- The server sends **no push notifications**.
- The server stores **no push tokens**.
- No push service is used (FCM, APNs or a paid provider).

This keeps M6 free and avoids an unapproved external service.

### 7.1 Reminder object (`ReminderResponse`)

| Field | Type | Rule |
|---|---|---|
| `id` | UUID | client id allowed; create is idempotent |
| `vehicleId` | UUID or null | one of the caller's live vehicles, otherwise 400 on `vehicleId` |
| `journeyId` | UUID or null | one of the caller's live journeys; only for `JOURNEY_DEPARTURE` (400 otherwise) |
| `reminderType` | enum | `CHARGE_BY`, `JOURNEY_DEPARTURE`, `SERVICE_DUE`, `TYRE_CHECK`, `CUSTOM` |
| `title` | string | 1–120 characters, trimmed, not blank |
| `note` | string or null | ≤ 500 characters |
| `dueAt` | instant | required |
| `repeatEveryDays` | int or null | 1–366 |
| `reminderStatus` | enum | `ACTIVE`, `COMPLETED`, `DISMISSED` |
| `completedAt` | instant or null | set by the server exactly when the status is `COMPLETED` |
| `syncVersion`, `changeSeq`, `clientUpdatedAt`, `createdAt`, `updatedAt` | | Phase 4 sync fields |

### 7.2 Endpoints (after approval)

| Method | Path | Rule |
|---|---|---|
| `GET` | `/api/v1/reminders[?status][&vehicleId]` | the caller's live reminders, by `dueAt` then id |
| `POST` | `/api/v1/reminders` | create. A replay returns 200 `Idempotent-Replay`; a different payload or a foreign id returns 409; a deleted id returns 410 |
| `GET` | `/api/v1/reminders/{id}` | 404 when it is not the caller's or is deleted |
| `PATCH` | `/api/v1/reminders/{id}` | `expectedSyncVersion` required; 409 with `record` when stale |
| `DELETE` | `/api/v1/reminders/{id}?expectedSyncVersion=` | soft delete, which becomes a feed `DELETE` tombstone |

**Status changes.**
- `ACTIVE` can become `COMPLETED` or `DISMISSED`.
- `COMPLETED` and `DISMISSED` can become `ACTIVE` again (reopen, which clears `completedAt`).
- **Completing a repeating reminder** does not finish it: `dueAt` moves forward by `repeatEveryDays` (repeatedly, until it is in the future) and the status stays `ACTIVE`.

**Sync feed.** Reminders appear as entity type `REMINDER`, with a `reminder` payload or a tombstone, in the same per-user `changeSeq` order as everything else. The V9 triggers reuse the V8 functions unchanged.

### 7.3 Notification preferences (fields added to `GET`/`PATCH /api/v1/me`)

| Field | Default | `PATCH` rule |
|---|---|---|
| `remindersEnabled` | `true` | boolean |
| `lowBatteryAlertPct` | `null` (off) | 5–50; send `0` to turn the alert off |
| `quietHoursStart`, `quietHoursEnd` | `null` | `"HH:mm"`, both or neither; send both as `""` to clear; may wrap past midnight (22:00–06:00), in the profile `timezone` |

They sync as part of `USER_PROFILE`, so no new feed type is needed.

### 7.4 What the app does with them (frontend)

- **Schedule local notifications** for active reminders. Skip them while `remindersEnabled = false`, and delay them during quiet hours.
- **Reschedule** after every sync pull, since reminders and preferences may change on another device.
- **Low battery:** show an alert when a battery reading taken on the device falls below `lowBatteryAlertPct`. The device decides this from its own readings; the server does not watch battery levels.
- **Never claim certainty:** a "charge by" reminder states the time the user chose, not a prediction.

### 7.5 Decisions for Krishna

1. **Approve, change or reject V9** (see the migration report).
2. **Approve or reject `expo-notifications`** (Expo's free local-notification module; no push service).
3. **Repeating reminders roll forward** on completion, rather than creating a new reminder each time.
4. **Preferences live on the profile** rather than in a separate table.
