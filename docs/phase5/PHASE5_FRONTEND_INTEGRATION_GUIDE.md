# EVORA Phase 5: Frontend Integration Guide

| | |
|---|---|
| For | Krishna (frontend owner) |
| From | Karteya (backend) |
| Contract | [PHASE5_API_CONTRACTS.md](PHASE5_API_CONTRACTS.md), the authoritative source for fields, status codes and offline rules |
| Status | **M1–M5: backend done, ready for frontend work.** M6: **proposed only**; do not build it until V9 and `expo-notifications` are approved |
| OpenAPI snapshot | [`openapi/evora-api.phase5.json`](openapi/evora-api.phase5.json), exported from the backend at the final Phase 5 head. Use it to regenerate client types. Its `servers` URL is the throwaway test stack; point your client at your own dev stack |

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

## M2: Battery Health and Energy Insights

The contract is in [PHASE5_API_CONTRACTS.md §3](PHASE5_API_CONTRACTS.md). The backend is implemented and tested, with no migration and no new dependency.

### What already exists in the frontend

- `evoraApi.createBatteryRecords` and `listBatteryRecords` exist.
- The sync engine uploads readings through the `BATTERY_RECORDS_CREATE` outbox operation into `local_battery_records`.
- There is no insights screen and no API method for `/battery-insights` yet.

### What M2 needs from the frontend

1. **API client.** Add `getBatteryInsights(vehicleId, from?, to?)` and `getBatteryInsightHistory(vehicleId, {from, to, bucket})` to `evoraApi.ts`, with zod schemas mirroring §3.3 and §3.4. Numbers may arrive with trailing decimals (for example `80.00`), so parse them as numbers, not strings.
2. **Vehicle insights screen** (from the vehicle detail screen):
   - Latest state of charge with its time and source badge.
   - State of health card:
     - show "Not reported yet" when `stateOfHealth` is `null`; **never compute or fill in SoH on the device**;
     - otherwise show `sohPct` and the date of the reading.
   - Efficiency card (Wh/km over the selected window):
     - when `unavailableReason` is set, show an explanation instead of a number: "Not enough driving data" for `NO_ENERGY_AND_DISTANCE_READINGS`, and "Less than 1 km recorded" for `DISTANCE_BELOW_MINIMUM`.
   - Catalogue comparison:
     - `vsCataloguePct`, with `spec.catalogueEfficiencyWhPerKm` shown as "Catalogue figure", never as the vehicle's own figure.
   - Reading mix: `readingsBySource`, so the user can see how much of the data is measured.
3. **History chart.**
   - Bucket picker DAY / WEEK / MONTH, with the window picker limited to 366 days.
   - Plot `avgSocPct` (with a min–max band if you like) and `efficiency.whPerKm`. Missing buckets are gaps, not zeros. Label the x-axis in the profile time zone, which the response gives as `timezone`.
4. **Provenance badges.** One component, used everywhere a figure is shown:

   | `provenance` | Badge text (suggested) |
   |---|---|
   | `MEASURED` | Measured |
   | `USER_ENTERED` | Entered by you |
   | `ESTIMATED` | Estimate |
   | `CATALOGUE` | Catalogue figure |

5. **Offline.**
   - Cache the last summary per vehicle and window (TanStack Query persistence or SQLite).
   - Show it with "as of {to}" when offline.
   - Invalidate it after the outbox finishes uploading `BATTERY_RECORDS_CREATE`, because readings still in the outbox are not counted by the server.

### Error handling

| Response | App behaviour |
|---|---|
| 404 | the vehicle was deleted or does not belong to this account: drop the cached insights and return to the vehicle list |
| 400 with `errors[0].field` `from` or `to` | the window picker produced an invalid range: reset it to the default 30 days |
| 401 | the standard token refresh and sign-in flow |

### Acceptance checks for M2 (frontend side)

1. With no readings: SoH "Not reported yet", efficiency unavailable, and the catalogue figure labelled as catalogue.
2. After uploading telemetry readings with distance and energy: Wh/km matches the server, with a "Measured" badge.
3. Adding one `ESTIMATED` reading switches the efficiency badge to "Estimate".
4. Changing the profile time zone moves readings between day buckets as in §3.4.
5. Offline: the cached insights are shown with "as of"; nothing crashes; insights refresh after reconnecting and syncing.
6. Another user's vehicle id gives the 404 handling, not someone else's data.

---

## M3: Journey Planning

The contract is in [PHASE5_API_CONTRACTS.md §4](PHASE5_API_CONTRACTS.md). Journeys and routes are unchanged. The new endpoint is `POST /api/v1/journey-estimates`. No migration and no new dependency.

### Finding that needs a frontend fix (honesty rule)

`createJourneyOfflineFirst` in `src/services/sync/syncEngine.ts` (route block, about lines 601–626) builds the offline route from **fixed placeholder numbers**:
- `totalDistanceKm: 130`
- `estimatedDurationMinutes: 210`
- `estimatedEnergyKwh: 22.5`
- `routeSource: 'MANUAL'`
- `confidenceLevel: 'MEDIUM'`

These values are synced to the server and shown in `app/journey/[id].tsx` as if they were estimates for the actual trip. This breaks the Phase 5 rule "do not invent route data". Please replace them:
1. **Online:** call `POST /api/v1/journey-estimates` and use `distance.km`, `drivingMinutes`, `energyKwh`, `max(0, arrivalSocPct)` and `confidenceLevel` from the response. Use `routeSource: 'MANUAL'` when the user entered the road distance, otherwise `'OFFLINE_CACHE'` or `'ONLINE_PLANNER'` as appropriate. Keep the full response with the route (for example in `waypointsSummary` notes, or locally) so its labels can be shown.
2. **Offline:** compute the same formulas locally (contract §4.2): haversine × 1.30, catalogue Wh/km from the cached spec, usable capacity, and 50 km/h. Store `confidenceLevel: 'LOW'`, or `'MEDIUM'` if the user typed the road distance, and label the result "Estimated offline".
3. If there is no efficiency figure (`NO_EFFICIENCY_DATA`), do **not** create a route with made-up energy. Save the journey without a route and show "Energy estimate unavailable for this vehicle".

The route field `estimatedArrivalSocPct` must be 0–100. When `arrivalSocPct` is negative, store 0, and show "Battery runs out before arrival: charging needed" from `chargingNeeded`.

### What M3 needs from the frontend

1. **API client:** add `estimateJourney(input)` with a zod schema for §4.2.
2. **Planner screen** (`app/(tabs)/planner.tsx`):
   - an optional "Road distance (km)" input;
   - show the estimate with an "Estimate" badge, its `confidenceLevel`, and the `limitations` as plain text (for example "No live traffic · No elevation · No weather · Charger availability not checked");
   - when `distance.basis = STRAIGHT_LINE_WITH_DETOUR_FACTOR`, say "Approximate distance (straight line × 1.3)";
   - efficiency source: "Your measured efficiency (last 90 days)" or "Catalogue figure";
   - `minimumChargingStops`: phrase it as "at least N charging stops".
3. **Journey detail** (`app/journey/[id].tsx`): show `routeSource` and `confidenceLevel` labels next to the route numbers (already partly shown). The duration is "driving time, excluding charging".
4. **Lifecycle actions:** start, pause, resume, complete and cancel through `PATCH` with `journeyStatus` and `expectedSyncVersion`, following the transition table in contract §4.1. Hide actions that the table does not allow.

### Error handling

| Response | App behaviour |
|---|---|
| 400 `roadDistanceKm` | "Road distance can't be shorter than the straight-line distance (N km)". The server message includes N |
| 400 `vehicleId` | the vehicle was deleted on another device: refresh the vehicles and ask the user to pick again |
| 400 `journeyStatus` | refresh the journey; the action is no longer allowed |
| 409 on `PATCH` | the standard conflict flow (`resolveConflictAcceptServer` / `resolveConflictOverwriteWithLocal`) |

### Acceptance checks for M3 (frontend side)

1. Chennai → Puducherry with no road distance: 177.4 km "approximate", LOW confidence, limitations shown.
2. The same trip with a road distance of 151.2 km: 21.168 kWh and arrival 35.73 % for a 40.5 kWh / 140 Wh/km spec (MEDIUM).
3. Offline: the same numbers as the server for the same inputs; the route is labelled "Estimated offline"; there are no placeholder numbers anywhere.
4. Starting 40 %, arriving −12.27 %: "charging needed, at least 1 stop"; the route stores arrival SoC 0.
5. The lifecycle buttons follow the transition table; a stale version shows the conflict UI.

---

## M4: Charging Station Discovery

The contract is in [PHASE5_API_CONTRACTS.md §5](PHASE5_API_CONTRACTS.md). The new endpoint is `GET /api/v1/stations/nearby`: public, with no token needed. No migration and no new dependency.

### What already exists in the frontend

- `searchStations` (bounding box) and `getStation` in `services/api/client.ts`.
- A SQLite station cache and the freshness tiers `fresh` / `recent` / `stale` in `data/local/repositories/catalogRepository.ts`.
- The stations tab and the station detail screen, which already show "NOT guaranteed live" and the status provenance.

### Findings that need a frontend fix (P5-N02)

1. `app/(tabs)/stations.tsx:141` and `app/station/[id].tsx:61` show **`'Kerala'`** when a station has no city or address. This invents a location. Show "Location not listed" instead.
2. The stations tab always searches a fixed Kerala box (`minLat: 9.2`, `maxLat: 10.8`, …). Search around a point the user chooses (current location if permission is granted, a typed place, or the map centre) using `/stations/nearby`.

### What M4 needs from the frontend

1. **API client:** add `searchStationsNearby({latitude, longitude, radiusKm?, connectorType?, minPowerKw?, limit?})` with a zod schema for §5.1. It works without a token.
2. **List rows:**
   - "{distanceKm} km away (straight line)";
   - connector types and max power;
   - an availability label following contract §5.2. In practice today, "Last reported … · {age} ago" or "Status unknown". **Only `LIVE_TELEMETRY` less than 5 minutes old may say "Live".**
3. **Filters:** connector type (default to the selected vehicle's primary connector) and minimum power. Radius chips: 10 / 25 / 50 / 100 km.
4. **Truncation:** when `truncated` is true, say "Showing the nearest {n}" so users know there are more.
5. **Operational state:** show `MAINTENANCE`, `OFFLINE` and `PLANNED` as badges rather than hiding the station.
6. **Offline:** show cached results with "catalogue synced {age} ago", and compute distances locally with the same haversine (Earth radius 6371.0088 km).

### Error handling

| Response | App behaviour |
|---|---|
| 400 on `latitude`, `longitude`, `radiusKm` or `limit` | fix the input; this should not happen from the UI |
| 429 | back off for `Retry-After` seconds; keep showing cached results |
| 404 on station detail | the station was removed from the catalogue: drop it from the cache |

### Acceptance checks for M4 (frontend side)

1. A nearby search from a chosen point lists stations nearest first, with straight-line distances.
2. No screen shows "Kerala", or any other made-up value, for a missing field.
3. No status is labelled live unless it is `LIVE_TELEMETRY` and less than 5 minutes old.
4. Offline: cached stations with their sync age; no crash.
5. Connector and power filters narrow the results; the truncation notice appears when applicable.

---

## M5: Charging Session Management

The contract is in [PHASE5_API_CONTRACTS.md §6](PHASE5_API_CONTRACTS.md). No migration and no new dependency.

### What already exists in the frontend

`logChargingSessionOfflineFirst` (`src/services/sync/syncEngine.ts`, about line 692):
- creates a session as `IN_PROGRESS` when there is no `endSocPct`, otherwise as `COMPLETED`;
- always uses `dataSource: 'MANUAL'`;
- sets `startedAt = endedAt = now` for a completed session.

Sessions are shown on the journey detail screen.

### What M5 needs from the frontend

1. **Prevent a second active session** for the same vehicle locally. Before creating an `IN_PROGRESS` session, check `local_charging_sessions` for one in progress on that vehicle and offer "End current session" instead. The server returns 409 `active-session-conflict`, which becomes `FAILED_PERMANENT` in the outbox, so preventing it is the good path.
2. **Map the new 409:** in `services/api/client.ts`, recognise `type` ending in `/active-session-conflict` and surface `activeSessionId` (for example as a new `CONFLICT_ACTIVE_SESSION` kind, or with a message), so the failed outbox item can link to the session.
3. **Validate SoC on the device:** end SoC ≥ start SoC, the same message as the server ("must not be below startSocPct").
4. **Logged sessions:** ask for the real start and end times instead of using `now` for both. A zero-length session distorts history and the summary window. If the user doesn't know the times, keep `startedAt` as the time they logged it and leave `endedAt` empty, rather than inventing a duration.
5. **Lifecycle buttons:** start / complete / abort / mark failed through `PATCH` with `sessionStatus`, following the table in contract §6.1. Hide transitions the table does not allow.
6. **Charging summary card** (per vehicle and overall) from `/charging-sessions/summary`:
   - energy, cost and average ₹/kWh, each with "from N of M sessions" (`sessionsWithEnergy`, `sessionsWithCost`) and a provenance badge (shared with M2);
   - when `averageCostPerKwhInr` is `null`, show "Not enough cost data".

### Error handling

| Response | App behaviour |
|---|---|
| 409 `active-session-conflict` | show "This vehicle is already charging" with a link to `activeSessionId` |
| 400 `endSocPct` | "End charge can't be lower than start charge" |
| 400 `sessionStatus` | refresh; the transition is no longer allowed |
| 409 sync conflict on `PATCH` | the standard conflict flow |

### Acceptance checks for M5 (frontend side)

1. Starting a second session on the same vehicle is blocked in the UI; on a race, the failed item shows the active session.
2. End SoC below start SoC is rejected before sending.
3. A logged session keeps the times the user entered.
4. Summary totals match the server, with "N of M sessions" and provenance badges; there is no average when there is no cost data.
5. Offline: start and complete a session, then sync. Exactly one session, no duplicates, and the lifecycle timestamps are kept.

---

## M6: Notifications and Reminders (PROPOSED; blocked)

The proposed contract is in [PHASE5_API_CONTRACTS.md §7](PHASE5_API_CONTRACTS.md). **Nothing is live yet.** M6 needs two approvals:
- migration V9 (see the [DB migration report](PHASE5_DB_MIGRATION_REPORT.md));
- the npm dependency **`expo-notifications`**, for local notifications.

Please do not add `expo-notifications` before approving it.

### When approved, the frontend will need

1. **SQLite:** `local_reminders`, mirroring §7.1, with outbox operations `REMINDER_CREATE`, `REMINDER_PATCH` and `REMINDER_DELETE` following the vehicle pattern (client id, `expectedSyncVersion`, conflict flow), and feed handling for the `REMINDER` entity type.
2. **Preferences:** the new profile fields (§7.3) in Settings: reminders on/off, low-battery threshold (off or 5–50 %), quiet hours.
3. **Scheduling:** after every sync pull, cancel and reschedule local notifications for active reminders. Respect `remindersEnabled` and quiet hours. Ask for notification permission only when the user creates their first reminder.
4. **Low battery:** after a reading is recorded on the device, alert when `socPct < lowBatteryAlertPct`, at most once per charge cycle.
5. **Honesty:** reminder texts state the user's chosen time; there are no predictions.

### Acceptance checks for M6 (frontend side, after approval)

1. A reminder created offline syncs once (no duplicate), and its notification fires at `dueAt`.
2. Completing a repeating reminder moves it to the next due date on every device after sync.
3. Quiet hours delay notifications; turning reminders off cancels all scheduled ones.
4. Signing out cancels all scheduled notifications, so the next user sees none of them.
