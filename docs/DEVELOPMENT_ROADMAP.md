# EVORA — Development Roadmap

This roadmap enforces strict phase gating. Progress is tracked against verified deliverables only.

---

## Phase 0: Project Foundation & Environment Alignment

- **Step 1 — Repository & Documentation Baseline (`COMPLETED`):**
  - Initialized GitHub repository (`KrishNah10/EVORA`), `main` branch, root `.gitignore`, and foundational architecture documentation.
- **Step 2 — Frontend Design System Baseline (`COMPLETED` — PR #1):**
  - Implemented React Native + Expo TypeScript workspace in `frontend/` with design system tokens (`src/theme/*`), reusable UI components (`src/components/ui/*`), and `StatusScreen` merged to `main`.

## Phase 1: Spring Boot Backend & Local PostgreSQL Foundation

- **Step 1 — Spring Boot 4.2.0 Initialization (`COMPLETED` on `feature/backend-foundation`):**
  - Initialized `backend/` with Java 25, Spring Boot 4.2.0, Maven Wrapper, `GET /api/v1/health`, Actuator `/actuator/health`, unit/MVC/context tests, and `README.md`.
- **Step 2 — Docker PostgreSQL 17 + Flyway Integration (`COMPLETED` on `feature/backend-foundation`):**
  - Configured `backend/compose.yaml` (`postgres:17-alpine`, `evora_dev`), `.env` / `.env.example`, `dev` Spring profile (`ddl-auto: validate`), and `V1__create_initial_schema.sql` creating the `evora` schema.

## Phase 2: Database Modeling, Migrations & Core Domain Entities

- **Step 1 — Database Architecture (`COMPLETED` on `feature/backend-foundation`):**
  - Designed the normalized 9-entity relational model (`user_profiles`, `vehicle_battery_specs`, `vehicles`, `charging_stations`, `charging_connectors`, `journeys`, `journey_routes`, `charging_sessions`, `battery_consumption_records`) for mobile SQLite offline sync in `backend/docs/DATABASE_DESIGN.md`.
- **Step 2 — Supabase Project Setup (`SUPERSEDED`, PR #3):** the `supabase` profile and setup guide were removed in Phase 3 when EVORA dropped Supabase.
- **Step 3 — Database Security Foundation (`SUPERSEDED`):** the Supabase role split (`evora_migrator`, `evora_app_runtime`), migration-window protocol and P001 `auth.users` FK step were removed with Supabase. Only the provisioning was ever run on the live project; its cleanup script is kept in `backend/docs/archive/supabase/`. Separate migration and runtime roles return under Phase 6 hardening.
- **Step 4 — Flyway Migrations (`V2`–`V5`) & JPA Entities (`COMPLETED` on `feature/database-security-foundation`):**
  - `V2`–`V5`, 9 JPA entities, 9 owner-scoped Spring Data repositories, and Testcontainers PostgreSQL 17 integration tests of migrations and referential integrity.

## Phase 3: Authentication & Core REST APIs (`BLOCKED` on owner decisions — see [`PHASE_3_HANDOVER.md`](PHASE_3_HANDOVER.md))

- **Step 1 — Auth, profiles, vehicles, spec catalog (`COMPLETED`, PR #6; not deployed):**
  - Lazy, race-safe provisioning of `evora.user_profiles`; `GET/PATCH /api/v1/me`; owner-scoped vehicle CRUD with soft delete and default-vehicle handling; read-only battery-spec catalog.
  - RFC 9457 problem-details errors; OpenAPI v1 document (`dev` profile).
- **Step 1b — Drop Supabase; local PostgreSQL + Keycloak (`COMPLETED`, PR #8; not deployed):**
  - Single local login `evora_app` (Flyway + application); Supabase profiles, role scripts and the `auth.users` FK removed.
  - Keycloak 26.8 in Docker Compose (realm `evora`, public client `evora-mobile` with code flow + PKCE); the API validates its tokens via JWKS (RS256/ES256; `iss`, `aud` contains `evora-api`, UUID `sub`), fail-closed when unconfigured, stateless, default security headers, opt-in CORS. 68 automated tests, plus a live Keycloak-to-API check.
- **Step 2a — Station discovery, journeys and route snapshots (`COMPLETED`, PR #9; not deployed):**
  - Bounding-box station search (connector/power filters, capped box and page size, `truncated` flag) and station detail.
  - Owner-scoped journeys: plan edits while `PLANNED`, enforced status transitions, offline start/completion times, soft delete. Versioned route snapshots with one selected route per journey. 92 automated tests.
- **Step 2b — Charging sessions and battery consumption APIs (`COMPLETED`, PR #10; not deployed):**
  - Owner-scoped charging sessions: planned, live or logged afterwards; enforced status transitions with stamped or offline times; station/connector consistency; late corrections; soft delete.
  - Append-only battery readings: atomic batch upload (up to 500) with idempotent retries by client id, vehicle time windows, per-journey series and latest reading. 120 automated tests.
- **Step 2c — Phase 3 verification (`COMPLETED`):** error-handling and edge-case tests (126 automated tests), a live Keycloak end-to-end run (hosted registration/login with PKCE, every endpoint, two-user isolation, logout: 51/51 checks), security review and handover report.
- **Step 3 — Battery-spec catalog seed data (`BLOCKED` — decision D1):** needs curated, source-attributed specifications and a new migration. Until then no vehicle can be created outside tests, because every vehicle needs a spec.
- **Production hosting (`NOT DECIDED`):** where PostgreSQL and Keycloak run in production (self-hosted or managed), with TLS, backups and a production Keycloak setup (not `start-dev`).
- **Account deletion (`BLOCKED` — decision D2):** remove a user's EVORA data when their Keycloak account is deleted. The cascade from `user_profiles` is in place; how the identity is removed, timing and retention need a decision.

## Phase 4: Offline-First Mobile Sync & SQLite Integration

- Implement **SQLite** local persistence and offline sync queues in the **React Native Android** app (`frontend/`).
- Connect `frontend/` screens to versioned Spring Boot `/api/v1` endpoints with Keycloak sign-in (OIDC authorization code + PKCE) and conflict-safe offline journey recovery.

## Phase 5: Battery Intelligence, Telemetry & Agentic Recommendations

- Implement deterministic battery consumption estimation and next-charging-stop prediction using historical `Wh/km` records.
- Add vehicle connectivity/telemetry integration where supported (retaining manual SoC fallback for non-connected EVs).
- Implement agentic journey recommendations grounded in deterministic EV calculations and cached offline fallback rules.

## Phase 6: End-to-End Verification & Production Hardening

- Verify online/offline transitions, Flyway migration rollouts, Android end-to-end flows, security/ownership enforcement, and observability before release.
