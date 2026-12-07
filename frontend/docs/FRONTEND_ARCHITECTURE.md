# EVORA — Frontend Architecture Specification

> **Status:** Phase 1, Step 2 — Architecture Planning Baseline *(Documentation only; no navigation, SQLite, API, map, or AI code is implemented yet, and no new packages have been installed).*
> **Target Platform:** Android first (Expo Development Builds, React Native `0.88.1`, Expo SDK `~58.1.1`, TypeScript `~6.0.3`, Node.js `22 LTS`).
> **Pilot Scope:** Kerala, India — Electric Four-Wheelers (`e-4W`) in MVP, followed by phased `e-2W` and isolated `battery-swapping` support.

---

## 1. Architecture Overview

EVORA's mobile client (`frontend/`) is an **offline-first, strictly typed React Native application** designed for a **two-person development team**. It separates presentation, client/server state, local SQLite persistence, deterministic EV range physics, and external API/map adapters into clear boundaries so features can ship incrementally without entangling UI components with network or storage details.

### Current Baseline (Verified on Disk)
As of Phase 1, Step 1 (with Phase 1 backend foundation merged on `main`), the repository state is:
- **Frontend (`frontend/`):** Expo SDK 58 (`~58.1.1`) + React `19.3.0` + React Native `0.88.1` + TypeScript `~6.0.3` baseline (`index.ts`, `App.tsx`, `app.json`, `tsconfig.json` with `strict: true`).
- **Existing Design System:** Centralized tokens in `src/theme/` (`colors.ts`, `typography.ts`, `spacing.ts`, `radius.ts`, `shadows.ts`) anchored on Midnight Black (`#080A08`), Frost White (`#F5F7F2`), and Neon Lime Green (`#B7FF00`), plus `src/components/ui/` (`AppText`, `AppButton`, `AppCard`, `AppBadge`) and `StatusScreen`.
- **Backend Baseline on `main`:** Commit `c6e3b61` (Merge PR #2) / `4c0c38c` established the **Spring Boot backend foundation** on `main`; however, the **OpenAPI v1 contract remains unfinalized**.
- **Not yet installed or implemented:** Expo Router, Zustand, TanStack Query, NetInfo, Expo SQLite, MapLibre, OpenAPI client generation, or test frameworks.

### Core Architectural Principles
1. **Offline-First Source of Truth:** During an active trip, `expo-sqlite` owns the durable local state and downloaded **Offline Corridor Bundle** (route geometry, elevation checkpoints, primary & backup charging stations, and freshness metadata). Loss of cellular connectivity in Kerala highway/ghat corridors degrades gracefully into cached corridor recovery without blocking UI interaction.
2. **Deterministic EV Physics Only:** All State-of-Charge (SoC), energy consumption (`Wh/km`), and reachability math lives in pure, side-effect-free TypeScript functions (`src/domain/ev/`) verified against shared deterministic JSON test vectors. AI/LLM services never compute battery math.
3. **Scoped Offline Guarantees:** MVP supports **cached corridor recovery** limited to downloaded corridor information (re-evaluating reachability and switching to pre-cached backup chargers along that corridor). Unrestricted offline road-network turn-by-turn rerouting is **future research** and out of MVP scope.
4. **Decoupled Spring Boot -> OpenAPI Contract:** `frontend/` communicates strictly through a versioned OpenAPI contract generated from the Spring Boot backend and validated at runtime on the client—never importing backend source code or assuming unfinalized endpoint schemas.

---

## 2. Proposed Folder Structure

This structure extends the existing `frontend/src/` layout (`theme/`, `components/ui/`, `screens/`) incrementally without rewriting the Phase 1 Step 1 design system:

```text
frontend/
├── assets/                          # Existing Expo icons & splash assets
├── docs/
│   └── FRONTEND_ARCHITECTURE.md     # This architecture specification
├── src/
│   ├── app/                         # Expo Router file-based routes (thin wrappers only)
│   │   ├── _layout.tsx              # Step 3: non-DB providers + ErrorBoundary; Phase 2: adds SQLite init gate
│   │   ├── (tabs)/
│   │   │   ├── _layout.tsx          # 5-tab bottom navigator
│   │   │   ├── index.tsx            # Home route -> HomeScreen
│   │   │   ├── planner.tsx          # Journey Planner route -> JourneyPlannerScreen
│   │   │   ├── stations.tsx         # Charging Stations route -> StationsScreen
│   │   │   ├── vehicle.tsx          # Vehicle Profile route -> VehicleProfileScreen
│   │   │   └── settings.tsx         # Settings route -> SettingsScreen
│   │   ├── journey/
│   │   │   └── [id].tsx             # Active/cached corridor execution & recovery
│   │   └── station/
│   │       └── [id].tsx             # Charging station details & backup options
│   ├── components/
│   │   ├── ui/                      # Existing design system primitives (AppText, etc.)
│   │   └── feedback/                # Shared LoadingState, EmptyState, OfflineBanner, ErrorBoundary
│   ├── domain/
│   │   └── ev/                      # Pure deterministic EV physics & corridor recovery
│   │       ├── __fixtures__/        # Shared deterministic JSON test vectors
│   │       ├── consumptionModel.ts
│   │       ├── socCalculator.ts
│   │       ├── corridorRecovery.ts
│   │       └── units.ts
│   ├── features/                    # Feature-sliced modules
│   │   ├── home/                    # Home dashboard & active bundle summary
│   │   ├── planner/                 # Route form, stop list, corridor bundle download
│   │   ├── stations/                # Station discovery, filters, freshness/confidence UI
│   │   ├── vehicle/                 # e-4W vehicle selection & manual SoC / future telemetry
│   │   ├── settings/                # Cache quotas/eviction, optional sync, app info
│   │   └── maps/                    # MapLibre wrapper & offline tile-pack adapter
│   ├── data/
│   │   └── local/                   # Expo SQLite database layer
│   │       ├── db.ts                # Connection & migration runner
│   │       ├── migrations/          # Versioned SQL schema migrations
│   │       └── repositories/        # Typed repositories (corridors, stations, vehicles, outbox)
│   ├── services/
│   │   ├── api/                     # Centralized OpenAPI-typed HTTP client & endpoint modules
│   │   │   ├── generated/           # Generated OpenAPI TypeScript types (*.generated.ts)
│   │   │   ├── client.ts
│   │   │   └── errors.ts
│   │   └── network/                 # Connectivity listener & sync outbox flush coordinator
│   ├── store/                       # Zustand client/session UI stores
│   ├── screens/                     # Existing Phase 0/1 StatusScreen (retained for diagnostics/reference)
│   └── theme/                       # Existing Phase 1 Step 1 design tokens
├── app.json
├── index.ts                         # Updated to 'expo-router/entry' when Expo Router is enabled
├── package.json
└── tsconfig.json
```

---

## 3. Module Responsibilities

| Module | Primary Responsibility | Strict Boundaries |
|---|---|---|
| `src/theme/` & `src/components/ui/` | Brand tokens (`#080A08`, `#F5F7F2`, `#B7FF00`) and stateless UI primitives. | Must remain unaware of routing, APIs, SQLite, or EV business rules. |
| `src/app/` | Route definitions, layout chrome, deep-link parameter parsing, and screen composition (`_layout.tsx` sets up non-DB providers in Step 3; SQLite init/migration gate is added in Phase 2). | Thin route files only; no API calls, SQL queries, or physics math inside route files. |
| `src/features/<name>/` | Feature-specific screens, components, and TanStack Query / Zustand hooks. | Features do not import directly from each other's internals; shared flows go through `domain/`, `data/`, or `services/`. |
| `src/features/maps/` | MapLibre map viewport, camera framing, route polyline, and station pin rendering. | Purely visual/interactive; zero SoC calculation or route-stop optimization logic. |
| `src/domain/ev/` | Pure TypeScript energy consumption, SoC feasibility, and cached corridor recovery functions. | Zero React, zero Expo, zero SQLite, and zero network imports; 100% deterministic. |
| `src/data/local/` | `expo-sqlite` schema migrations, local persistence, cache TTL/LRU eviction, and sync outbox. | Raw SQL is encapsulated inside repositories; UI never writes SQL strings. |
| `src/services/api/` | Typed HTTP transport, `AbortController` timeouts, OpenAPI-generated types, runtime response validation, and normalized `ApiError`. | Does not hold UI state; returns validated DTO/domain payloads to TanStack Query or repositories. |
| `src/services/network/` | Single NetInfo connectivity listener bridging `onlineManager` in TanStack Query, plus Phase 2+ `sync_outbox` flush coordinator. | Single source of truth for connectivity state; not duplicated in Zustand or an independent connectivity store. |
| `src/store/` | Temporary client/UI state in Zustand (transient planner inputs, filters, list/map view mode). | Never stores durable drafts/journeys, TanStack Query caches, or duplicate connectivity state. |

---

## 4. Navigation Flow

### Expo Router Evaluation
- **Recommendation:** Adopt **Expo Router** (`expo-router`) as the navigation framework, aligning with `frontend/AGENTS.md` and Expo SDK 58.
- **Why Selected:**
  - File-based routing in `src/app/` eliminates boilerplate navigator wiring for a two-person team while keeping React Navigation's native Android stack/tab behavior underneath.
  - Built-in typed routes and deep-link support (`evora://journey/<id>`, `evora://station/<id>`) simplify notifications and future agentic co-pilot links.
  - Native `ErrorBoundary` exports per route segment integrate cleanly with offline/corrupt-bundle recovery.
- **Required Migration Checks (Before Enabling Expo Router):**
  1. **Existing `index.ts` Entry-Point Migration:** Replace `registerRootComponent(App)` in `frontend/index.ts` cleanly or remove the legacy entry wrapper in favor of Expo Router's entry.
  2. **Expo Router Entry-Point Configuration:** Update `frontend/package.json` `"main"` from `"index.ts"` to `"expo-router/entry"`.
  3. **Existing `App.tsx` Handling:** Move root providers, `StatusBar`, and theme background setup from `frontend/App.tsx` into `src/app/_layout.tsx`, and retire or repurpose `App.tsx` while preserving `StatusScreen.tsx` as a diagnostic/design-system reference if needed.
  4. **Expo Router Configuration & Plugin Compatibility:** Verify `expo-router` plugin, `"scheme": "evora"`, and SDK `~58.1.1` peer package compatibility (`react-native-screens`, `react-native-safe-area-context`, `expo-linking`, `expo-constants`) in `app.json` via `npx.cmd expo install --check` and `expo-doctor`.
  5. **Typed Route Configuration:** Verify `experiments.typedRoutes` generation against installed TypeScript `~6.0.3` before relying on typed `<Link>` / `router` helpers.
  6. **Android Deep-Link Testing:** Validate Android intent filters (`evora://journey/<id>`, `evora://station/<id>`) using `adb` intent launches on an Android Development Build.
- Until `expo-router` is installed and migrated, `index.ts` + `App.tsx` + `StatusScreen.tsx` remain the active root.

### Tab & Stack Organization

```text
Root Stack (src/app/_layout.tsx)
├── (tabs) — Bottom Tab Navigator (Midnight Black #080A08 bar, Neon Lime #B7FF00 active tint)
│   ├── index.tsx      ("Home")             -> Quick overview, active offline bundle shortcut
│   ├── planner.tsx    ("Planner")          -> Trip inputs, e-4W selection, stop plan & offline download
│   ├── stations.tsx   ("Stations")         -> Station directory / MapLibre view, connector & freshness filters
│   ├── vehicle.tsx    ("Vehicle")          -> e-4W profile manager & manual SoC baseline
│   └── settings.tsx   ("Settings")         -> Cache quota/eviction, optional sync account, system info
│
├── journey/[id].tsx   (Stack Detail)       -> Active corridor view, offline recovery & backup charger switch
└── station/[id].tsx   (Stack Detail)       -> Station specs, freshness confidence & backup alternatives
```

### Navigation Rules
- **Tab Bar Preservation:** Top-level switching uses `(tabs)`. Deep drill-downs (`journey/[id]`, `station/[id]`) push onto the root stack above the tab bar so active journey monitoring stays focused without accidental tab switches.
- **Phased Root Provider Gating:** Phase 1 Step 3 configures `_layout.tsx` strictly with non-database providers (`AppErrorBoundary`, `QueryClientProvider`, and NetInfo's `onlineManager` subscription). Database initialization and SQLite migration gating are added to `_layout.tsx` only when `expo-sqlite` is introduced in Phase 2.
- **Offline-Safe Transitions (Phase 2+):** Navigating from `Home` or `Planner` to `journey/[id]` reads directly from `expo-sqlite` by `corridorId`, ensuring active navigation views open instantaneously even in airplane mode.

---

## 5. State Management Strategy

EVORA separates state into **three strict, non-overlapping layers** plus a dedicated NetInfo connectivity signal:

```text
+-------------------------------------------------------------------------+
| 1. TEMPORARY UI STATE (Zustand)                                         |
|    - Transient planner inputs while actively editing a form             |
|    - Active list/map filters (connector types, min kW, confidence tier) |
|    - Ephemeral view flags (stations list vs. map toggle)                |
|    * Never stores saved journey drafts, SQLite entities, or NetInfo     |
+-------------------------------------------------------------------------+
                                    |
+-------------------------------------------------------------------------+
| 2. REMOTE REQUEST LIFECYCLE & SERVER REFRESH (TanStack Query)           |
|    - Remote request status, deduplication, backoff, and server refresh  |
|    - `offlineFirst` controls pause/retry only; NO SQLite persistence    |
+-------------------------------------------------------------------------+
                                    |
+-------------------------------------------------------------------------+
| 3. DURABLE LOCAL PERSISTENCE (Expo SQLite)                              |
|    - Saved journey drafts (survive app restarts)                        |
|    - Downloaded Offline Corridor Bundles & active journeys              |
|    - Saved vehicle profiles & queued `sync_outbox` submissions          |
+-------------------------------------------------------------------------+
```

### Layer Definitions & Rules
- **Zustand (Temporary UI State Only):** Holds short-lived UI state in memory (active form controls while typing, filter selections, map/list mode) with selector-based subscriptions to avoid unnecessary re-renders.
  - **Temporary Inputs vs. Saved Drafts:** Unsubmitted transient edits during an editing session live in Zustand; **saved journey drafts** that must survive application restarts are written explicitly to **Expo SQLite** (Phase 2+).
  - **Connectivity State Rule:** Connectivity status **must come directly from NetInfo** (`src/services/network/`). **Do not maintain a duplicate connectivity state in Zustand or in a separate independently maintained connectivity store.**
- **TanStack Query (Remote Request Lifecycle & Server Refresh):** Coordinates remote API requests, loading/error states, request deduplication, retry backoff, and server refresh—never acting as a second durable source of truth alongside SQLite.
  - **NetInfo + TanStack Query Integration:** A single NetInfo listener in `src/services/network/` updates TanStack Query's `onlineManager.setEventListener(...)` so remote queries/refreshes pause and resume cleanly based on NetInfo without duplicating connectivity state.
  - **Important Clarification:** TanStack Query's `networkMode: 'offlineFirst'` only determines how queries/mutations pause or run relative to `onlineManager` status—**it does NOT automatically provide SQLite persistence**.
- **Expo SQLite (Canonical Offline Source of Truth — Phase 2+):** **Single canonical source of truth** for all persisted offline entities (downloaded corridor bundles, cached stations, saved journey drafts, active journeys, saved e-4W vehicle profiles, and the sync outbox). Avoid maintaining two competing canonical copies of the same durable data between TanStack Query's in-memory cache and SQLite.

### Explicit Offline-First Data Flow (Phase 2+)
For persisted screens (journeys, corridor bundles, cached stations, vehicle profiles):
1. **Read locally persisted data** from the canonical `expo-sqlite` repository.
2. **Display cached information immediately** (with clear freshness badges derived from `last_verified_at`).
3. **Attempt remote refresh when connectivity allows** (coordinated by NetInfo `onlineManager` + TanStack Query).
4. **Validate the remote response** using runtime structural/schema validation at the API boundary before accepting it.
5. **Persist successful updates transactionally into SQLite** via the repository.
6. **Refresh the UI from the persisted SQLite result** (keeping SQLite as the single canonical copy for durable entities).
7. **Preserve local data when synchronization fails**—never overwrite or delete valid cached SQLite records on network, timeout, or server errors.

---

## 6. API Architecture

The Spring Boot backend foundation is merged on `main` (`c6e3b61` / `4c0c38c`), while the **OpenAPI v1 contract remains unfinalized**. No endpoint paths or payloads are assumed finalized here; all network communication sits behind an OpenAPI-first adapter boundary.

### OpenAPI-First Contract Pipeline
```text
Spring Boot -> OpenAPI specification -> openapi-typescript -> generated TypeScript types -> typed frontend API client
```
1. **Spring Boot** exposes the versioned `/api/v1` OpenAPI specification once endpoints are finalized.
2. **`openapi-typescript`** generates compile-time types into `src/services/api/generated/openapi.types.ts` (excluded from Git via `.gitignore` `*.generated.ts`, or regenerated per contract release).
3. **Runtime Response Validation (Mandatory):** Generated OpenAPI TypeScript types provide **compile-time assistance only** and do not validate server payloads at runtime; a TypeScript type assertion (`as ...`) alone is never sufficient. Every API client method must perform **actual runtime structural/schema validation** (via a runtime schema validator such as `zod` or explicit runtime field-by-field validators) on parsed JSON before accepting remote data, updating UI state, or persisting into SQLite, throwing `CONTRACT_MISMATCH` on malformed payloads.

### Centralized Typed API Client (`src/services/api/client.ts`)
- **Configuration:** Reads `EXPO_PUBLIC_API_BASE_URL` (validated at startup; fails explicitly in development if misconfigured).
- **Timeout Strategy (`AbortController`):** Implement explicit request timeouts using `AbortController` paired with `setTimeout` and `finally { clearTimeout(...) }` cleanup. **Do not assume `AbortSignal.timeout` is supported** in React Native / Hermes without runtime verification.
- **Request Headers:** Injects `Accept: application/json`, `Content-Type: application/json`, `X-Client-Version`, and optional `Authorization: Bearer <token>` only when optional account synchronization is active.
- **Normalized Error Contract (`errors.ts`):** Accommodates transport failures and **Spring Boot error responses** (e.g., RFC 7807 `ProblemDetail` `type`/`title`/`status`/`detail`, Spring Boot default JSON `{ timestamp, status, error, message, path }`, and Bean Validation field-error maps) into a single discriminated union `ApiError`:
  - `NETWORK_OFFLINE` (connectivity confirmed offline by NetInfo before/during request; fail fast without burning retries)
  - `NETWORK_TRANSPORT_ERROR` (general DNS resolution, socket, TLS, or connection-refused/reset transport failures when NetInfo does not confirm offline; eligible for bounded retry on idempotent requests)
  - `TIMEOUT` (`AbortController` timeout triggered on weak cellular; eligible for bounded retry on idempotent requests)
  - `VALIDATION_ERROR` (HTTP 400/422 with normalized field error details from Spring Boot validation payloads)
  - `UNAUTHORIZED` (HTTP 401 — triggers optional sync re-auth prompt without blocking local offline access)
  - `NOT_FOUND` (HTTP 404)
  - `SERVER_ERROR` (HTTP 5xx — eligible for bounded retry on idempotent requests)
  - `CONTRACT_MISMATCH` (runtime structural/schema validation failed against expected contract)

---

## 7. Offline-First Data Flow

### Expo SQLite Responsibilities & Repositories (`src/data/local/`) — Introduced in Phase 2
`expo-sqlite` is introduced in **Phase 2** as the **canonical durable local persistence** store (ADR-004). Once introduced in Phase 2, versioned SQL migrations run via an initialization gate in `src/app/_layout.tsx` before persistence-dependent screens mount so **saved journeys and saved journey drafts survive application restarts**.

Key logical tables (exact DDL deferred to Phase 2 implementation):
- `vehicle_profiles`: Selected/custom `e-4W` specs (usable battery `kWh`, connector types, baseline `Wh/km`, default reserve `%`), supporting anonymous local creation.
- `journey_drafts`: User-saved journey drafts (`draft_id`, `origin_json`, `destination_json`, `vehicle_id`, `initial_soc`, `reserve_soc`, `updated_at`) surviving restarts independently of Zustand form state.
- `corridor_bundles`: Downloaded Kerala trip bundles (`bundle_id`, `origin_label`, `destination_label`, `encoded_polyline`, `elevation_checkpoints_json`, `downloaded_at`, `expires_at`, `is_active`, `last_accessed_at`, `byte_size`).
- `cached_stations`: Primary and ranked backup stations linked to a `bundle_id`, storing `lat`, `lng`, `connectors_json`, `power_kw`, `source_type`, `last_verified_at`, derived/recomputed `freshness_tier`, `confidence_score`, `is_backup`, and—if provided by the eventual backend contract—separate availability fields (`availability_status`, `availability_source`, `availability_updated_at`).
- `active_journey`: Current trip checkpoint (`bundle_id`, `last_known_soc`, `last_odometer_km`, `active_stop_id`, `updated_at`).
- `sync_outbox`: Offline-queued submissions (`outbox_id`, `operation_type`, `payload_json`, `idempotency_key`, `retry_count`, `next_retry_at`, `status`, `created_at`).

### Online-to-Offline Corridor Download & Recovery Flow

```text
[Online] User plans Kerala trip (e.g., Kochi -> Munnar)
   │
   ├─> TanStack Query calls Backend /api/v1 route & corridor packager
   ├─> Runtime schema validator verifies response; CorridorBundleRepository persists to Expo SQLite
   └─> (Subject to MapLibre PoC) TileManager downloads bounded corridor vector tile pack
   │
[Signal Drops on Ghat/Highway]
   │
   ├─> NetInfo updates TanStack Query onlineManager (Offline); UI shows non-blocking OfflineBanner
   ├─> Journey screen continues reading downloaded route, elevation checkpoints & cached stations from SQLite
   ├─> User updates SoC manually (or future e-4W telemetry adapter in Phase 5)
   ├─> Pure `domain/ev/corridorRecovery.ts` detects planned stop falls below reserve buffer
   └─> App promotes highest-confidence reachable backup charger from `cached_stations`
   │
[Connectivity Restored]
   │
   └─> Sync coordinator flushes `sync_outbox` (idempotent, bounded retry), refreshes via API, and persists updates back to SQLite
```

### Cache Expiration, Freshness, Availability Separation, Eviction & Outbox Rules
- **Freshness vs. Availability Separation:**
  - **Station-Data Freshness** measures how recently station metadata was verified (`last_verified_at`), categorized into derived freshness tiers: **`fresh`**, **`recent`**, **`stale`**, and **`unknown`**.
  - **Actual Charger Availability** (whether plugs are currently free/occupied/out-of-service) is a distinct concern stored in separate fields with its own `availability_source` and `availability_updated_at` timestamp (if/when provided by the backend contract).
  - **Strict Display Rule:** A recently verified (`fresh`) cached station record **does NOT prove that a charger is currently available**. **Cached availability must never be labeled or displayed as live availability**—cached station cards must clearly show `"Cached"` provenance and the relevant timestamps.
  - **Stored `freshness_tier` Consistency:** Freshness tiers should ideally be derived dynamically from `last_verified_at` and the freshness policy; if `freshness_tier` is also stored in `cached_stations` for SQL filtering, it must be **recomputed on read (or via a centralized freshness policy helper on app resume / query)** against `last_verified_at` and current clock time so stored values never stay falsely `fresh` as time passes.
- **Cache Size Limits & Eviction:**
  - Enforce separate configurable storage budgets for SQLite corridor metadata and offline tile packs (capping concurrent downloaded corridors and zoom depth).
  - **Active Protection:** Any bundle linked to an `is_active = true` journey is **protected against automatic eviction**.
  - **LRU + TTL Cleanup:** Expired (`expires_at < now`) or oldest `last_accessed_at` inactive bundles and their associated tile packs are pruned when approaching storage quotas, with manual inspection and deletion controls in `Settings`.
- **Outbox Synchronization Rules:**
  - Every `sync_outbox` entry carries a client-generated **idempotency key** so retries never duplicate station check-ins or trip logs on the server.
  - Synchronization processes FIFO with **bounded retry** (exponential backoff up to a fixed `maxRetries` cap; permanently failing 4xx items are marked `failed`/quarantined rather than retried forever).
  - Outbox flush runs only when NetInfo reports connectivity and user consent/optional auth rules are satisfied.
- **Offline Boundary Reminder:** **Offline corridor recovery is strictly limited to downloaded corridor information.** If the driver leaves the downloaded corridor where no cached stations or tiles exist, the UI states clearly that **unrestricted offline routing is not supported in MVP** rather than fabricating a route.

---

## 8. Map & EV Domain Separation

### MapLibre Integration (`src/features/maps/`) — Proof of Concept Required
- **Adapter Pattern:** Wrap `@maplibre/maplibre-react-native` behind `CorridorMapView` and `TilePackManager` interfaces so map UI stays decoupled from routing and EV domain logic.
- **Unvalidated PoC Status:** **Offline tile downloading and PMTiles integration with MapLibre are NOT yet validated and require a dedicated technical Proof of Concept (PoC)** before Phase 2 feature commitment.
- **Mandatory PoC Validation Checklist:**
  1. **Expo SDK Compatibility:** Verify `@maplibre/maplibre-react-native` compatibility with installed Expo SDK `~58.1.1` and React Native `0.88.1`.
  2. **Android Development Build Compatibility:** Confirm clean `expo prebuild` and Gradle compilation on JDK 17 + Android SDK (`expo.android.package` configured).
  3. **Offline Tile Storage & Retrieval:** Validate bounded corridor tile pack download (and PMTiles vs. native MapLibre offline region pack behavior) on Android storage.
  4. **Offline Rendering After Restart:** Verify cached tiles render cleanly after a cold application restart with airplane mode enabled.
  5. **Attribution & Licensing:** Verify OSM/tile-provider attribution visibility and compliance with ADR-002 licensing terms.
  6. **Cache Quota & Eviction:** Verify tile-pack byte-size measurement and deletion when corridor bundles are evicted.
- **Zero Business Logic in Maps:** Map components accept already-computed GeoJSON polylines and station markers with confidence badges; they never calculate energy consumption, charging duration, or SoC feasibility.

### Deterministic EV Domain (`src/domain/ev/`) & AI Boundary (ADR-003)
- **Pure Functions:** `consumptionModel.ts` and `socCalculator.ts` take explicit vehicle parameters, segment distances, elevation deltas, and ambient/HVAC factors to output `Wh/km` and arrival `% SoC`.
- **Shared Test Vector Parity:** A JSON fixture suite (`src/domain/ev/__fixtures__/`) mirrors the backend's deterministic test vectors so mobile offline recovery and backend route planning produce identical numbers within defined floating-point tolerance.
- **AI Separation:** Future conversational co-pilot UI (`Phase 4`) acts solely as a thin interface to backend tool-calling endpoints and offline deterministic quick-actions. No client or cloud LLM ever calculates range, SoC, or charger reachability.

---

## 9. Error, Loading & Retry Architecture

Every async screen consumes a consistent state model mapped directly to existing design system components (`AppCard`, `AppBadge`, `AppButton`, `AppText`):

| State | Visual Treatment | Retry / Fallback Behavior |
|---|---|---|
| **Loading** | Skeleton/spinner inside `#111411` (`surface`) card with clear status copy (`AppText`). | Bounded timeout (e.g., 10–15s) so weak cellular connections do not hang indefinitely. |
| **Empty** | `AppCard` explaining why no items exist (e.g., no downloaded corridors yet) + primary `AppButton` CTA. | Guides user directly to next valid action. |
| **Offline (Cached Available)** | `AppBadge` (`tone="warning"`, `"Offline · Cached Data"`) + explicit `last_verified_at` / availability timestamps. | Reads canonical `expo-sqlite` bundle immediately; never labels cached availability as live; disables cloud-only actions cleanly. |
| **Network / Server Error** | `AppCard` with `AppBadge` (`tone="error"`) + plain-language cause (`ApiError`). | Fail fast on `NETWORK_OFFLINE`; bounded exponential backoff (max 2 retries) on transient `NETWORK_TRANSPORT_ERROR`, `TIMEOUT`, or `SERVER_ERROR` for idempotent GETs + manual `AppButton` retry; preserves and falls back to SQLite if cached data exists. |
| **Uncaught Render Error** | `AppErrorBoundary` at root (`_layout.tsx`) and `journey/[id].tsx` on `#080A08` background. | Offers safe `"Reload Screen"` / `"Return Home"` recovery without wiping `expo-sqlite` state. |

---

## 10. Testing Architecture

> **Pre-Install Dependency Gate:** Before any testing libraries (`jest`, `jest-expo`, `@testing-library/react-native`, `expo-router/testing-library`) or runtime packages are installed in future steps, their exact versions **must** be verified for compatibility against the installed Expo SDK (`~58.1.1`), React (`19.3.0`), React Native (`0.88.1`), and TypeScript (`~6.0.3`) via `npx.cmd expo install --check` and `npx.cmd expo-doctor`. No packages are installed in this step.

| Layer | Recommended Tooling | Target Phase & Verification Focus |
|---|---|---|
| **Unit Tests** | `jest` / `jest-expo` | **Step 3+:** UI/store helpers; **Step 4:** pure `src/domain/ev/` equations against shared JSON test vectors, `ApiError` normalization (`NETWORK_OFFLINE` vs. `NETWORK_TRANSPORT_ERROR`), runtime schema validators; **Phase 2:** SQLite cache eviction, freshness recomputation & TTL rules. |
| **Component Tests** | `@testing-library/react-native` | **Step 3+:** Design system primitives (`AppButton` disabled/loading/accessibility states, `AppBadge` tones, `AppCard`, `AppText`) and feature loading/empty/error/offline states. |
| **Navigation Tests** | `expo-router/testing-library` | **Step 3+:** Route rendering for all 5 tabs, deep-link params (`journey/[id]`, `station/[id]`), and invalid route fallback. |
| **Offline Storage Tests** | `jest` (mocked SQLite driver) + Android Dev Build integration | **Phase 2+:** Schema migration idempotency, journey draft persistence across restarts, active-trip eviction protection, freshness recomputation, and `sync_outbox` idempotency/retry bounds. |
| **Integration Tests** | `@testing-library/react-native` + mocked HTTP (`msw` or fetch mock) | **Phase 2+:** Online trip fetch -> runtime structural validation -> transactional SQLite persistence -> UI refresh -> simulated offline SoC drop -> deterministic backup station switch. |

---

## 11. Security Considerations

1. **No Private API Credentials in Frontend:** Only public non-secret configuration (`EXPO_PUBLIC_API_BASE_URL`, public map style URLs) may appear in `EXPO_PUBLIC_*` env vars. LLM provider keys, private CPO/OCPI tokens, and signing secrets must **never** be bundled in `frontend/`.
2. **Location Permission Minimization:** Request foreground (`when-in-use`) location permission only when the user opens location-dependent map/planner flows; do not request background location in MVP unless explicitly consented for active turn-by-turn navigation, and avoid persisting high-precision raw location history unnecessarily.
3. **Sensitive Information & Token Redaction from Logs:** Application loggers and crash/error reporters must redact `Authorization` headers, bearer tokens, account identifiers, and exact origin/home coordinates from error payloads and console output.
4. **Optional Auth Token Storage & User Consent:** Core features work anonymously without login. Optional account-based synchronization requires explicit **user consent** before uploading local vehicle profiles, trip logs, or station check-ins; auth tokens must be stored in `expo-secure-store` (Android Keystore-backed), never in `expo-sqlite` or `AsyncStorage`.
5. **Local Data Deletion:** `Settings` must provide explicit user controls to delete cached corridor bundles, saved journey drafts, local vehicle profiles, and queued outbox entries—and sign-out must wipe stored tokens from `expo-secure-store`.
6. **Safe Handling of Queued Offline Submissions:** `sync_outbox` rows must never store raw auth tokens or passwords, must validate/sanitize payloads before replay, must respect current user consent and auth state at flush time, and must stop retrying permanently rejected submissions after bounded retries.
7. **Transport & Boundary Validation:** Enforce HTTPS in non-local environments and validate untrusted server responses and deep-link route parameters at API and repository boundaries.

---

## 12. Dependency Recommendations (NOT Installed Yet)

All packages below are **recommendations only**—none are installed in Phase 1 Step 2. Every addition must pass Expo SDK `~58.1.1` / React `19.3.0` / RN `0.88.1` / TypeScript `~6.0.3` compatibility verification prior to installation:

| Phase | Package | Purpose | Notes |
|---|---|---|---|
| **Phase 1 Step 3 (Navigation)** | `expo-router`, `react-native-screens`, `react-native-safe-area-context`, `expo-linking`, `expo-constants` | File-based tab/stack navigation & safe-area insets | Install via `npx.cmd expo install` after entry-point migration checks. |
| **Phase 1 Step 3 (State & Connectivity)** | `zustand`, `@tanstack/react-query`, `@react-native-community/netinfo` | Temporary UI state, remote request lifecycle, NetInfo `onlineManager` connectivity | Verify SDK 58 compatibility before install. |
| **Phase 1 Step 3 (Testing)** | `jest`, `jest-expo`, `@testing-library/react-native` | Unit, component & navigation tests | Verify `jest-expo` / React 19 compatibility prior to install. |
| **Phase 1 Step 4 (API Types & Validation)** | `openapi-typescript`, runtime schema validator (e.g., `zod`) | OpenAPI compile-time TS codegen & mandatory runtime response validation | Deferred until Step 4 when Spring Boot OpenAPI v1 contract work begins. |
| **Phase 2 (Offline Persistence & Maps)** | `expo-sqlite`, `expo-file-system`, `@maplibre/maplibre-react-native` | Canonical local SQLite DB, tile storage, offline vector maps | Introduces SQLite init/migration gate in `_layout.tsx`; MapLibre + PMTiles require PoC validation and Expo Development Builds (`android.package` in `app.json`). |
| **Phase 3 (Optional Sync Auth)** | `expo-secure-store` | Encrypted credential storage for optional account sync | Deferred until optional sync phase. |

---

## 13. Implementation Roadmap (Frontend Phases)

1. **Phase 1, Step 3 — Navigation, State, NetInfo & Testing Skeleton:** After completing Expo SDK compatibility and Expo Router migration checks, install **only** navigation (`expo-router` + peer libs), `zustand`, `@tanstack/react-query`, `@react-native-community/netinfo`, and testing packages (`jest`, `jest-expo`, `@testing-library/react-native`). Set up `src/app/` thin route shells, non-database root providers in `_layout.tsx` (`AppErrorBoundary`, `QueryClientProvider`, NetInfo `onlineManager` bridge), and shared feedback components (`OfflineBanner`, `EmptyState`, `LoadingState`).
2. **Phase 1, Step 4 — Deterministic EV Domain & OpenAPI Client Shell:** Install `openapi-typescript` and a runtime schema validator (e.g., `zod`). Implement pure `src/domain/ev/` modules with shared JSON test vectors, plus `src/services/api/` (`AbortController` timeouts, Spring Boot error normalization, runtime structural validation, and `NETWORK_OFFLINE` vs. `NETWORK_TRANSPORT_ERROR` classification) aligned with the Spring Boot OpenAPI v1 spec.
3. **Phase 2 — Expo SQLite, Migration Gate & MapLibre PoC:** Install `expo-sqlite`, `expo-file-system`, and `@maplibre/maplibre-react-native` (after PoC validation). Add the SQLite initialization and migration gate to `src/app/_layout.tsx`, implement canonical SQLite repositories (`journey_drafts`, `corridor_bundles`, `cached_stations`, `active_journey`, `sync_outbox`), LRU+TTL eviction, freshness recomputation, and bounded Kerala corridor integration.
4. **Phase 3 — Station Confidence & Optional Sync:** Wire station freshness vs. separate availability displays, `sync_outbox` flush (idempotent, bounded retry), and optional `expo-secure-store` account synchronization with user consent.
5. **Phase 4 & 5 — AI Co-Pilot & Phased Telemetry:** Add conversational UI backed by backend deterministic tools, followed by e-4W OBD-II/OEM adapters and subsequent `e-2W` / `battery-swapping` rollouts.

---

## 14. Architecture Decisions, Trade-Offs & Unresolved Questions

### Key Trade-Offs
- **Expo Router vs. Manual React Navigation:** Chosen for clean deep-linking, conventions, and reduced boilerplate for two developers; requires migrating `index.ts` entry and installing peer packages.
- **Zustand + TanStack Query vs. Redux Toolkit:** Chosen to strictly separate temporary UI state (Zustand) from remote request lifecycle/refresh (TanStack Query) and durable local persistence (Expo SQLite), while sourcing connectivity strictly from NetInfo.
- **Expo SQLite Repositories vs. WatermelonDB / PowerSync:** Chosen for direct SQL control over geospatial bounding/backup queries and zero third-party sync-server lock-in; requires writing explicit migrations and outbox sync logic.
- **Cached Corridor Recovery vs. Full Offline Rerouting:** Keeps MVP realistic, fast, and verifiable on mid-tier Android phones without shipping multi-hundred-MB India routing graphs to devices.

### Unresolved Questions (Requiring Future Input)
1. **OpenAPI v1 Contract Finalization:** The Spring Boot backend foundation (`4c0c38c`) is merged into `main` (`c6e3b61`), while the OpenAPI v1 specification, endpoint paths, Spring Boot error payload structure, and corridor bundle DTOs remain unfinalized and must be aligned before Phase 1 Step 4 integration.
2. **MapLibre + PMTiles Offline Proof of Concept (ADR-002):** Execute the Phase 2 PoC to validate Expo SDK 58 / Android Development Build compatibility, PMTiles vs. native offline region packs, cold-restart offline rendering, licensing/attribution, and eviction behavior.
3. **Shared Test Vector Repository Location:** Decide whether deterministic SoC JSON test vectors will live in a root `/contracts/` directory or be synced between `backend/` and `frontend/`.
4. **Android Application ID & UI Style Config:** Confirm final `expo.android.package` identifier (e.g., `com.evora.app`) and update `app.json` `"userInterfaceStyle": "dark"` (currently `"light"`) before Expo Router / Phase 2 Development Builds.
5. **Numeric Cache Quotas & Freshness Policy Thresholds:** Define default numeric limits (max total offline cache MB, bundle `expires_at` TTL, and `last_verified_at` cutoffs for `fresh` vs. `recent` vs. `stale` tiers) plus whether the backend contract includes separate charger availability fields.
