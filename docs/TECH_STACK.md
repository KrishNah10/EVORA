# EVORA — Technology Stack Specification

> **Status:** **Approved Technology Stack (Phase 0, Step 3).** Dependencies will be installed incrementally per roadmap phase—do not install packages prematurely or add unapproved libraries.

## 1. Approved Stack Overview

| Layer | Approved Technology | Role & Justification |
|---|---|---|
| **Mobile Frontend** | **React Native + Expo Development Builds** (TypeScript) | Cross-platform Android/iOS client supporting custom native modules (MapLibre, SQLite, future BLE) via Expo CNG/prebuild. |
| **Local Mobile Persistence** | **Expo SQLite (`expo-sqlite`)** + FileSystem Tile Cache | Offline-first storage for journeys, vehicle profiles, cached corridor bundles, and bounded MapLibre tile packs (ADR-004). |
| **Backend Runtime & API** | **Node.js + TypeScript + Fastify** | High-throughput, schema-first REST API server with modular plugin isolation and native OpenAPI integration. |
| **API Contract & Codegen** | **OpenAPI + Generated Frontend TypeScript Types** | Versioned `/api/v1` contract owned by `backend/`; `frontend/` consumes generated TS types without runtime coupling. |
| **Database & Geospatial** | **PostgreSQL + PostGIS** | Relational + geospatial (`GEOGRAPHY`, `GIST`, `ST_DWithin`, corridor queries) engine in a single database. |
| **Database Access** | **Drizzle ORM + Typed PostGIS SQL** | Type-safe relational schema/migrations via Drizzle paired with explicit typed SQL queries for PostGIS spatial operations. |
| **Maps & Map Data** | **MapLibre + OpenStreetMap (OSM)** | Open-source vector rendering with offline map viewing via a licensed tile-download strategy (ADR-002). |
| **Routing Engine** | **Valhalla** | Self-hosted OSM routing engine supporting elevation weighting, EV-aware costing, and India road-class restrictions (ADR-001). |
| **AI / Agentic Layer** | **Provider-Independent Tool-Calling Architecture** | Pluggable LLM provider interface executing contextual recommendations via deterministic backend tools; never computes battery math (ADR-003). |
| **Version Control** | **Git + GitHub** | `main` baseline branch with Conventional Commits and PR verification gates. |

## 2. Stack Trade-Offs & Operational Constraints

### 2.1 Mobile: React Native + Expo Development Builds (TypeScript)
- **Why Approved:** Supports native SDKs required by MapLibre and `expo-sqlite` (which cannot run in Expo Go) while preserving TypeScript across client and server.
- **Operational Constraint:** Requires **Expo Development Builds** (`expo prebuild` / Android Gradle builds). On Windows, reliable Android builds require **JDK 17 LTS**, `ANDROID_HOME`, and `adb` properly configured in the active environment.

### 2.2 Backend: Node.js + TypeScript + Fastify
- **Why Approved:** Schema-driven validation integrates cleanly with **OpenAPI** spec generation, keeps boilerplate low, and handles concurrent I/O for Valhalla routing, station feed ingestion, and AI tool calls.
- **Node.js Version Compatibility & Standardization:**
  - **Project Standard:** Target **Node.js 22 LTS** as the standardized runtime baseline (enforced via `.nvmrc` and `package.json` `engines` during Phase 1 scaffolding) so native modules and Expo CLI tooling remain on an actively supported LTS release.
  - **Local Machine Observation:** The current development machine has **Node.js v24.18.0** installed. Because newer non-LTS or recently released majors can occasionally lag in native npm prebuilds, dependencies added in Phase 1 must be verified on both the standardized Node 22 LTS target and local Node 24.18.0 (or standardized locally via `nvm-windows`/Node 22 LTS if native build incompatibilities arise).

### 2.3 Database Access: Drizzle ORM + Typed PostGIS SQL
- **Why Approved:** Resolves ORM limitations around PostGIS geometry/geography types—Drizzle manages standard relational tables and migrations cleanly while spatial corridor queries (`ST_DWithin`, `ST_LineLocatePoint`) use explicit, parameterized, typed SQL helpers instead of brittle ORM workarounds.
- **Local Dev Note:** Local PostgreSQL 17 on the current workstation does not yet include the PostGIS extension and Docker is not installed; Phase 1 setup will require either enabling PostGIS (via Docker Desktop or PostgreSQL Stack Builder) or provisioning a managed PostgreSQL + PostGIS development instance.

### 2.4 Maps, Routing & Licensed Tile Downloads (ADR-001 & ADR-002)
- **Valhalla + OSM:** Enables custom EV costing, elevation integration, and avoidance rules (critical for Indian highway/ghat profiles and future 2W expressway restrictions) without per-request commercial routing fees.
- **Licensed Tile-Download Strategy:** MapLibre offline packs must use a tile source whose terms explicitly permit mobile offline caching (self-hosted vector tile server/PMTiles or a commercially licensed tile provider), respecting attribution and client cache size quotas.

### 2.5 OpenAPI Contract & Deterministic Test Vectors
- **OpenAPI Codegen:** Eliminates manual type duplication between `backend/` and `frontend/` while preserving strict package isolation.
- **Shared Test Vectors:** Deterministic SoC and Wh/km equations live independently in `backend/` (optimizer) and `frontend/` (offline corridor recovery) and are cross-verified against a shared JSON test-vector suite so offline and online predictions stay mathematically identical.

### 2.6 Provider-Independent AI & Phased Telemetry (ADR-003 & ADR-005)
- **AI Service Interface:** Abstracts LLM providers behind a uniform tool-calling contract so models/vendors can be swapped without changing domain logic; offline fallback uses deterministic quick actions.
- **Telemetry & Swapping:** Telemetry is phased behind an adapter interface (manual SoC in MVP, compatible OBD-II/OEM integrations for e-4W, future research for e-2W). Battery swapping is isolated in its own domain module.
