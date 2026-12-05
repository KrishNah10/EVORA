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
- **Step 2 — Flyway Migrations (`V2`–`V5`) & JPA Entities (`NEXT`):**
  - Implement incremental Flyway migrations (`V2`–`V5`), matching JPA `@Entity` classes, Spring Data JPA repositories, and integration validation against PostgreSQL 17.

## Phase 3: Supabase Auth Integration & Core REST APIs

- Configure Spring Security JWT validation against **Supabase Auth** and lazy provisioning of `evora.user_profiles`.
- Implement authenticated, ownership-scoped REST endpoints for vehicles, battery specifications, charging station discovery, journeys, charging sessions, and battery consumption tracking.
- Connect the backend to **Supabase PostgreSQL** for cloud environments while keeping Docker PostgreSQL 17 for local development.

## Phase 4: Offline-First Mobile Sync & SQLite Integration

- Implement **SQLite** local persistence and offline sync queues in the **React Native Android** app (`frontend/`).
- Connect `frontend/` screens to versioned Spring Boot `/api/v1` endpoints with Supabase Auth session handling and conflict-safe offline journey recovery.

## Phase 5: Battery Intelligence, Telemetry & Agentic Recommendations

- Implement deterministic battery consumption estimation and next-charging-stop prediction using historical `Wh/km` records.
- Add vehicle connectivity/telemetry integration where supported (retaining manual SoC fallback for non-connected EVs).
- Implement agentic journey recommendations grounded in deterministic EV calculations and cached offline fallback rules.

## Phase 6: End-to-End Verification & Production Hardening

- Verify online/offline transitions, Flyway migration rollouts, Android end-to-end flows, security/ownership enforcement, and observability before release.
