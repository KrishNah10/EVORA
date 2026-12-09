# EVORA Phase 5: Frontend Integration Guide

| | |
|---|---|
| For | Krishna (frontend owner) |
| From | Karteya (backend) |
| Contract | [PHASE5_API_CONTRACTS.md](PHASE5_API_CONTRACTS.md), the authoritative source for fields, status codes and offline rules |
| Status | **M1 Vehicle Management: ready for frontend work.** M2–M6 follow per milestone |

This guide turns each contract into screens, states and offline behaviour. It reuses the Phase 4 frontend infrastructure as it is:
- auth: `authManager`, PKCE;
- SQLite: `userEntityRepository`, the outbox;
- sync: `syncEngine`, `SyncProvider`;
- UI: `components/feedback` (`EmptyState`, `LoadingState`, `OfflineBanner`, `SyncStatusBadge`), `components/ui`, `uiStore` (zustand).

**No new dependencies are needed for M1.**

---

## M1: Vehicle Management

### What already exists (`src/app/(tabs)/vehicle.tsx`, `src/services/sync/syncEngine.ts`)

- Vehicle list from SQLite (`listLocalVehicles`).
- Add form: nickname, plate, reserve SoC, spec picker.
- **Set default**, and **Delete** without a confirmation step.
- Offline-first operations already in the engine:
  - `createVehicleOfflineFirst` → `VEHICLE_CREATE`;
  - `updateVehicleOfflineFirst` → `VEHICLE_PATCH`;
  - `deleteEntityOfflineFirst` → `VEHICLE_DELETE`.
- Conflict helpers: `resolveConflictAcceptServer` and `resolveConflictOverwriteWithLocal`.
- Verified on Android in Phase 4: offline create, outbox survives a force-stop, reconnect sync, no duplicates, account isolation.

### What M1 needs from the frontend

| # | Screen / state | Requirement | Backend dependency |
|---|---|---|---|
| 1 | **Vehicle list** | Active vehicles first, default marked. A collapsible **Archived** section (`vehicleStatus === 'ARCHIVED'`) underneath. Tap a vehicle to open its detail. Read from SQLite and refresh through the sync cycle | `GET /api/v1/vehicles[?status=]` (optional for online refresh; the offline source is the sync feed) |
| 2 | **Add vehicle** | Existing form plus optional VIN, telemetry capability (default `NONE`) and target charge SoC. Client-side validation mirrors §1.1 of the contract (see below). Save goes to `createVehicleOfflineFirst` | `POST` with client `id` |
| 3 | **Vehicle detail** (new route, e.g. `vehicle/[id]`) | All fields, plus the battery spec summary from the cached catalogue (`cached_battery_specs`): usable kWh, range, connectors. Show the sync badge | — |
| 4 | **Edit vehicle** | Same fields as add, prefilled. Send **only changed fields** plus `expectedSyncVersion` = the local `sync_version`. An emptied optional text field sends `""` (it clears on the server) | `PATCH` |
| 5 | **Archive / restore** | Action on the detail screen. Archive sends `{ vehicleStatus: 'ARCHIVED' }`. Disable **Make default** while archived. Restore sends `{ vehicleStatus: 'ACTIVE' }` | `PATCH` ([P5] rules) |
| 6 | **Delete confirmation** | Modal: "Delete permanently? Journeys and sessions keep their history. Use Archive if you just stopped using this car." Confirm calls `deleteEntityOfflineFirst` | `DELETE ?expectedSyncVersion=` |
| 7 | **Loading** | `LoadingState` only on the first load with an empty DB and a sync in flight. Otherwise render SQLite data immediately | — |
| 8 | **Empty** | `EmptyState`: "No vehicles yet. Pick a battery spec to add your EV." Also: active vehicles but none default → banner "Choose a default vehicle" | — |
| 9 | **Validation errors** | Inline per field. On a server `400`, map `errors[].field` to the input. Field names match the request JSON | Problem Details `errors[]` |
| 10 | **Offline** | `OfflineBanner` when NetInfo is offline. Every action still works and queues | — |
| 11 | **Sync pending / completed** | Per-vehicle `SyncStatusBadge`: pending when `pending_sync = 1` or an outbox row exists for the vehicle id; synced otherwise; **conflict** when a `sync_conflicts` row exists (tap it to resolve) | — |

### Client-side validation (same rules as the server)

| Field | Rule |
|---|---|
| nickname | required, 1–80 characters after trimming |
| registration plate | ≤ 20 characters, stored upper-case |
| VIN | optional, ≤ 32 characters, letters and digits only, stored upper-case |
| telemetry provider | allowed only when capability ≠ `NONE`, ≤ 60 characters |
| min reserve SoC | 0–50, at most 2 decimals |
| target charge SoC | 50–100, at most 2 decimals |
| spec | required, from the cached catalogue |

### Outbox and error handling

- **Freeze the request body when queueing**, and replay exactly that body. The server's idempotency fingerprint covers every create field: a re-serialised body after a local edit would get a `409`.
- **Edit while the create is pending:** update the local row and queue the `VEHICLE_PATCH` *after* the `VEHICLE_CREATE` (FIFO). Its `expectedSyncVersion` is `1` (a fresh create's version).

**Server responses when flushing:**

| Response | Action |
|---|---|
| `201`, or `200` + `Idempotent-Replay` | done |
| `409` with title `Sync version conflict` | create a `sync_conflicts` row from `record`, and show "Server has a newer version: keep server / re-apply mine" |
| `409` with title `Conflict` on a create | VIN clash or id clash. Mark it failed and show "This VIN is already on another of your vehicles" when the queued body has a VIN |
| `400` | permanent: mark failed and show the field errors. Do not retry |
| `404` / `410` | the vehicle is gone on the server: drop the local row and outbox items, and show a toast |
| `401` | refresh the token, then retry |
| `5xx` / network | retry with backoff (existing behaviour) |

### Acceptance checks for M1 (frontend side)

Krishna to run on Android with evidence:
1. Add, edit, archive, restore and delete, each online and offline.
2. Offline add → force-stop → relaunch: the vehicle and its outbox item are still there.
3. Reconnect: synced, with exactly 1 server row (`id` unchanged).
4. Edit the same vehicle on two devices or users to trigger the conflict flow.
5. Sign out, sign in as another user: no vehicles leak.
6. `npm run typecheck`, `npm run lint` and Jest all green. New tests cover the edit diffing (only changed fields) and the archive/default rule.

Backend acceptance evidence for M1 is in the [acceptance matrix](PHASE5_FEATURE_ACCEPTANCE_MATRIX.md).

---

## M2–M6

Each module gets a section here when its contract is published (see the inventory in [PHASE5_API_CONTRACTS.md §2](PHASE5_API_CONTRACTS.md)).
