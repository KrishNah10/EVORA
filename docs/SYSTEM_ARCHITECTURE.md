# EVORA — System Architecture

> **Status:** Finalized Phase 0 Architecture Baseline (ADR-001 through ADR-005 approved).

## 1. Architectural Principles

1. **Offline-First by Design:** The mobile app maintains an `expo-sqlite` local database for active journeys, vehicle profiles, and downloaded corridor bundles, paired with bounded MapLibre offline map tiles. Network availability enhances planning and live freshness rather than gating active corridor navigation.
2. **Deterministic Physics + Provider-Independent AI:** Energy consumption, SoC feasibility, and stop optimization are executed exclusively by deterministic domain services verified via shared test vectors. The AI layer uses a provider-independent tool-calling interface for contextual recommendations and explanations—never computing battery math.
3. **Strict Frontend/Backend Separation via OpenAPI:** `frontend/` and `backend/` maintain independent runtimes and dependencies. Client-server communication uses versioned `/api/v1` **OpenAPI** specifications, with **generated TypeScript types** consumed by `frontend/`.
4. **Domain Isolation:** Plug-in charging, **battery swapping** (separate domain module), vehicle telemetry, and offline corridor packaging are isolated behind clean domain boundaries and adapter interfaces.

## 2. High-Level System Context

```text
+-----------------------------------------------------------------------+
|                      EVORA Mobile App (frontend/)                     |
|  - React Native + Expo Development Builds (TypeScript)                |
|  - OpenAPI-Generated Client Types (no backend runtime imports)        |
|  - MapLibre Offline Viewer (licensed tile-download packs)             |
|  - Local Persistence: Expo SQLite + Bounded FileSystem Tile Cache     |
|  - On-Device Cached Corridor Recovery & Deterministic SoC Engine      |
|  - Telemetry Adapter Interface (Manual SoC -> Phased OBD-II / OEM)    |
+-----------------------------------+-----------------------------------+
                                    | HTTPS (REST/JSON via OpenAPI v1)
                                    | Optional Auth Token (Sync Opt-In)
+-----------------------------------v-----------------------------------+
|                     EVORA Backend Platform (backend/)                 |
|                                                                       |
|  +-------------------------+    +----------------------------------+  |
|  | API Gateway (Fastify)   |    | Provider-Independent AI Service  |  |
|  | - OpenAPI / Validation  |--->| - Tool-Calling Orchestrator      |  |
|  | - Optional Auth / Sync  |    | - Grounded Deterministic Tools   |  |
|  +------------+------------+    +----------------+-----------------+  |
|               |                                  |                    |
|               v                                  v                    |
|  +-----------------------------------------------------------------+  |
|  |                      Core Domain Services                       |  |
|  |  - EV Route & Plug-in Charging Stop Optimizer                   |  |
|  |  - Deterministic Energy Consumption & Elevation Physics Model   |  |
|  |  - Offline Corridor Bundle Packager                             |  |
|  |  - Station Freshness & Availability Confidence Service          |  |
|  |  - Battery Swapping Domain Module (Isolated Bounded Context)    |  |
|  +---------------+-------------------------------+-----------------+  |
|                  |                               |                    |
|  +---------------v------------+    +-------------v-----------------+  |
|  | PostgreSQL + PostGIS       |    | External Infrastructure       |  |
|  | (Drizzle ORM + Typed SQL)  |    | - Valhalla (OSM + Elevation)  |  |
|  | - Stations & Freshness     |    | - Public / Partner CPO Feeds  |  |
|  | - Vehicles & Trips         |    | - Tile Provider / LLM APIs    |  |
|  | - Swap Networks (Module)   |    |                               |  |
|  +----------------------------+    +-------------------------------+  |
+-----------------------------------------------------------------------+
```

## 3. Subsystem Breakdown & Cross-Cutting Strategies

### 3.1 Shared Contracts & Deterministic Consistency
- **OpenAPI Contract Strategy:** `backend/` owns and publishes versioned OpenAPI v1 schemas for all endpoints, DTOs, error payloads, and corridor bundle formats. `frontend/` generates TypeScript request/response types directly from the OpenAPI artifact during build/dev tooling—preventing runtime coupling between repositories.
- **Deterministic Battery Math & Shared Test Vectors:** Because `backend/` (route optimization) and `frontend/` (offline corridor recovery) both execute deterministic SoC/Wh-per-km calculations without sharing runtime code, both implementations must pass a shared, versioned suite of **deterministic JSON test vectors** (covering flat highway, steep ghat climb/descent, regen caps, HVAC load, and reserve SoC margins) to guarantee identical outputs across client and server.

### 3.2 Offline Recovery vs. Full Offline Rerouting
- **MVP Scope — Cached Corridor Recovery:**
  - Before departure (while online), the backend packages an **Offline Corridor Bundle** containing the primary Valhalla route polyline, segment elevation checkpoints, primary charging stops, ranked backup charging stations within corridor buffers, freshness metadata, and bounded MapLibre tile packs.
  - If connectivity drops mid-trip and telemetry or manual SoC updates indicate higher-than-predicted consumption, the on-device deterministic recovery engine recalculates reachability along the cached corridor and promotes a pre-cached, reachable backup station.
- **Future Research — Full Offline Road-Network Rerouting:**
  - Arbitrary turn-by-turn road-graph rerouting off the cached corridor without cellular connectivity requires an embedded on-device routing graph engine and is explicitly classified as **future research**, outside MVP scope.

### 3.3 Offline Cache Limits & Eviction Policy
To protect storage and performance on mid-tier Android devices:
- **Bounded Corridor Downloads:** Tile downloads and corridor bundles must be restricted to the active route bounding corridor, capped zoom levels, and a configurable corridor buffer radius.
- **Storage Quotas:** Enforce explicit per-corridor and total local cache size budgets (separate quotas for MapLibre tile files and `expo-sqlite` corridor records).
- **Eviction Policy:**
  - Active/pinned journeys are **protected from automatic eviction**.
  - Completed or expired corridor bundles and their associated tile packs are evicted using an **LRU + TTL** policy once cache thresholds are approached, with user-visible cache size inspection and manual clear controls.

### 3.4 Data Freshness & Availability Confidence
- Every charging station and connector entry tracks: `source_type` (`public`, `partner`, `community`), `last_verified_at`, `status_updated_at`, `freshness_tier` (e.g., `live`, `recent`, `stale`, `unknown`), and a computed **availability confidence** indicator.
- Route stop ranking weighs connector compatibility, charging speed, availability confidence, and proximity of backup chargers.
- Stale or unverified stations are explicitly badged in UI and paired with higher-confidence fallback stops when available.

### 3.5 Separate Battery-Swapping Domain
- **Battery Swapping** is architected as a separate domain module (`swapping`) distinct from plug-in EV charging (`charging`), with its own entities and rules:
  - Swap network / operator compatibility and user subscription or pack-compatibility checks,
  - Discrete pack exchange semantics (fixed swap duration and post-swap SoC state rather than continuous kW charging curves),
  - Pack/bay availability confidence.
- This module is decoupled so e-4W plug-in MVP delivery is unblocked while keeping clean schema boundaries for subsequent e-2W/swap rollouts.

### 3.6 Authentication & Anonymous Local Usage
- **MVP Default — Anonymous Local-First Usage:** Users can configure local vehicle profiles, plan routes (using anonymous session/request headers where needed), and download offline corridor bundles into `expo-sqlite` without creating an account.
- **Optional Account-Based Synchronization:** Users who opt in can authenticate (token-based/stateless JWT via `/api/v1`) to synchronize vehicles, saved places, preferences, and trip logs across devices. Local anonymous records support clean merge/import upon optional sign-in.

### 3.7 Phased Vehicle Telemetry
- **MVP Baseline:** Manual SoC and odometer/consumption entry with deterministic calibration feedback.
- **e-4W Phase:** Compatible OBD-II BLE dongles or supported manufacturer/OEM integrations behind a unified `TelemetryProvider` adapter interface.
- **e-2W Phase:** Subject to manufacturer-specific integration research (non-standard interfaces across Indian 2W OEMs).

## 4. Finalized Architecture Decision Records (ADRs)

| Decision ID | Topic | Finalized Decision | Rationale & Scope Notes |
|---|---|---|---|
| **ADR-001** | **Maps, OSM & Routing Engine** | **MapLibre + OpenStreetMap + Valhalla** | Online routing and elevation-aware EV costing run through Valhalla on the backend. MVP offline resilience uses cached corridor bundles and backup charging stations; full offline road-network rerouting is future research. |
| **ADR-002** | **Offline Map Viewing** | **MapLibre offline map viewing with a licensed tile-download strategy** | Complies with tile-provider licensing/attribution rules and avoids ToS violations associated with scraping/caching proprietary commercial map APIs. |
| **ADR-003** | **AI / Agentic Runtime** | **Provider-independent tool-calling AI service interface** | Abstract provider adapter invokes deterministic backend tools for contextual recommendations and contingency explanations; AI never performs deterministic battery or SoC calculations. |
| **ADR-004** | **Local Mobile Persistence** | **Expo SQLite (`expo-sqlite`)** | Stores local journey state, vehicle profiles, offline corridor bundles, and sync queues reliably without third-party sync-server lock-in. |
| **ADR-005** | **Vehicle Telemetry & Swapping** | **Phased telemetry + separate battery-swapping data model** | e-4W may integrate compatible OBD-II or manufacturer feeds after manual SoC baseline; e-2W requires manufacturer-specific research; battery swapping uses an isolated domain model. |
