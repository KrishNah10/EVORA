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

- **Step 1 — Database Architecture & Supabase Alignment (`COMPLETED` on `feature/backend-foundation`):**
  - Designed the normalized 9-entity relational model (`user_profiles`, `vehicle_battery_specs`, `vehicles`, `charging_stations`, `charging_connectors`, `journeys`, `journey_routes`, `charging_sessions`, `battery_consumption_records`) aligned with Supabase Auth (`auth.users(id)`), Supabase PostgreSQL, and mobile SQLite offline sync in `backend/docs/DATABASE_DESIGN.md`.
- **Step 2 — Supabase Project Setup (`COMPLETED` — PR #3):**
  - Configured the `supabase` profile (Session Pooler, SSL `require`, `SUPABASE_FLYWAY_ENABLED=false` guard) and `backend/docs/SUPABASE_SETUP.md`.
- **Step 3 — Database Security Foundation (`COMPLETED` locally on `feature/database-security-foundation`; cloud execution `PENDING OWNER APPROVAL`):**
  - Least-privilege roles (`evora_migrator`, `evora_app_runtime`), the private `evora` schema, the migration-window protocol, the P001 `auth.users` FK step, rollbacks, and a read-only audit. All in `backend/docs/database/security/`, rehearsed end to end on `supabase/postgres:17.12.0.005`. Not yet executed on the live project.
- **Step 4 — Flyway Migrations (`V2`–`V5`) & JPA Entities (`COMPLETED` on `feature/database-security-foundation`):**
  - `V2`–`V5` plus the `afterMigrate` callback, 9 JPA entities, 9 owner-scoped Spring Data repositories, the `migrate` job profile, and 43 automated tests, including Testcontainers PostgreSQL 17 integration tests of migrations, role privileges, and referential integrity.

## Phase 3: Supabase Auth Integration & Core REST APIs (`IN PROGRESS`)

- **Step 1 — Auth, profiles, vehicles, spec catalog (`COMPLETED` locally on `feature/phase3-auth-core-api`; not deployed):**
  - Spring Security resource server validating Supabase access tokens via JWKS (ES256/RS256; `iss`, `aud`, `role`, UUID `sub`), fail-closed when unconfigured, stateless, default security headers, opt-in CORS.
  - Lazy, race-safe provisioning of `evora.user_profiles`; `GET/PATCH /api/v1/me`; owner-scoped vehicle CRUD with soft delete and default-vehicle handling; read-only battery-spec catalog.
  - RFC 9457 problem-details errors; OpenAPI v1 document (`dev` profile). 82 automated tests.
- **Step 2 — Charging station discovery, journeys, charging sessions, battery consumption APIs (`NOT STARTED`).**
- **Step 3 — Battery-spec catalog seed data (`NOT STARTED`):** needs curated, source-attributed specifications and a new migration (applied in a migration window).
- Connect the backend to **Supabase PostgreSQL** for cloud environments while keeping Docker PostgreSQL 17 for local development (blocked on the production migration checkpoints).

## Phase 4: Offline-First Mobile Sync & SQLite Integration

- Implement **SQLite** local persistence and offline sync queues in the **React Native Android** app (`frontend/`).
- Connect `frontend/` screens to versioned Spring Boot `/api/v1` endpoints with Supabase Auth session handling and conflict-safe offline journey recovery.

## Phase 5: Battery Intelligence, Telemetry & Agentic Recommendations

- Implement deterministic battery consumption estimation and next-charging-stop prediction using historical `Wh/km` records.
- Add vehicle connectivity/telemetry integration where supported (retaining manual SoC fallback for non-connected EVs).
- Implement agentic journey recommendations grounded in deterministic EV calculations and cached offline fallback rules.

## Phase 6: End-to-End Verification & Production Hardening

- Verify online/offline transitions, Flyway migration rollouts, Android end-to-end flows, security/ownership enforcement, and observability before release.
