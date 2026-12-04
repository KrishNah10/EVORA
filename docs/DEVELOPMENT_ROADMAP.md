# EVORA — Development Roadmap

This roadmap enforces strict phase gating. Progress is tracked against verified deliverables only.

---

## Phase 0: Project Foundation & Environment Readiness

- **Step 1 — Foundation Audit & Skeleton (`COMPLETED`):**
  - Audited initial workspace, relocated repository outside OneDrive to `C:\PROJECTS\EVORA`, initialized `.git`, created `frontend/`, `backend/`, `docs/`, `.gitignore`, and `README.md`.
- **Step 2 — Environment Revalidation & Architecture Review (`COMPLETED`):**
  - Verified local tooling (`Node.js v24.18.0`, `Git 2.55.0`, Android SDK + AVDs on disk) and documented critical Windows environment blockers (JDK 27 instead of JDK 17, active shell missing `JAVA_HOME`/`ANDROID_HOME`/`adb`, PowerShell blocking `npm.ps1`, PostgreSQL 17 missing PostGIS, no Docker/WSL).
  - Identified documentation gaps and architectural decisions requiring sign-off.
- **Step 3 — Architecture Finalization & Git Baseline (`COMPLETED`):**
  - Locked approved technology stack, Kerala pilot scope (e-4W first), and **ADR-001 through ADR-005**.
  - Finalized all five architecture/workflow docs, hardened `.gitignore`, updated `README.md`, switched Git branch to `main`, and created the clean initial baseline commit.
- **Next Gate — Environment Remediation & Minimal Workspace Scaffolding (`PENDING`):**
  - Remediate local Windows environment: install **JDK 17 LTS**, point `JAVA_HOME` to JDK 17 ahead of legacy Java 8 stubs, refresh `JAVA_HOME`/`ANDROID_HOME`/`adb` into the active shell/IDE session, and configure PowerShell `CurrentUser RemoteSigned` (plus Node 22 LTS alignment check and PostGIS/Docker provisioning plan).
  - Create minimal `backend/` (Fastify + TS + OpenAPI health endpoint) and `frontend/` (Expo TS baseline) scaffolds with verification only.

## Phase 1: Core Domain, OpenAPI Contracts & Geospatial Backend Foundation

- Provision **PostgreSQL + PostGIS** (local Docker/PostGIS or approved dev instance) and configure **Drizzle ORM + typed PostGIS SQL**.
- Stand up **Valhalla** routing instance with Kerala, India OSM extract + elevation data for development validation.
- Define **OpenAPI v1** contracts and configure **generated frontend TypeScript types**.
- Model core tables: e-4W vehicle profiles (with vehicle-class extensibility for e-2W), charging stations, connectors, **freshness & availability confidence metadata**, and anonymous/optional-account trip records.
- Implement deterministic **Energy Consumption & SoC Engine** plus shared **deterministic JSON test vectors**.
- Implement **Battery-Aware Route & Charging Stop Optimizer** and **Offline Corridor Bundle Packager** endpoints.

## Phase 2: Offline-First Mobile Client & Cached Corridor Recovery

- Implement clean mobile module boundaries (`domain/`, `data/local/`, `data/remote/`, `presentation/`) consuming OpenAPI-generated TS types.
- Implement `expo-sqlite` schema, **Offline Corridor Bundle** persistence, and **bounded cache eviction policy** (LRU + TTL with active-trip protection).
- Integrate **MapLibre** with licensed offline tile-download packs for Kerala pilot corridors.
- Implement **On-Device Cached Corridor Recovery Engine** verified against the shared deterministic SoC test vectors (switching to cached backup stations offline).
- Support **anonymous local-first usage** out of the box.

## Phase 3: Charging Station Intelligence, Confidence & Optional Sync

- Integrate verified public and partner charging station data sources with explicit `last_verified_at` freshness indicators and availability confidence scoring.
- Implement optional account authentication and background synchronization for vehicles, preferences, and queued offline check-ins/telemetry.
- Add user personalization (preferred networks, connector filters, minimum arrival SoC buffers).

## Phase 4: Provider-Independent Agentic Co-Pilot

- Implement backend **Provider-Independent AI Service Interface** with tool-calling grounded strictly in deterministic EV endpoints (never computing battery math in the LLM).
- Add conversational trip co-pilot UI for stop trade-off explanations and contingency re-planning, with deterministic offline quick-action fallbacks.

## Phase 5: Phased Vehicle Telemetry, e-2W Rollout & Battery Swapping

- Implement unified `TelemetryProvider` adapter interface: compatible e-4W OBD-II/BLE or OEM integrations (retaining manual SoC fallback).
- Conduct manufacturer-specific integration research for **electric two-wheelers (e-2W)** and execute e-2W rollout.
- Implement the isolated **Battery Swapping** domain module (swap compatibility, eligibility, and pack/bay availability model).

## Phase 6: Field Validation, Research & Production Hardening

- Field-test Kerala pilot corridors across online/offline transitions (coastal, highway, and ghat terrain).
- Performance, storage quota, and battery profiling on target Android devices.
- Security audit, API rate limiting, observability, CI/CD automation, and **future research** evaluation of full offline road-network rerouting.
