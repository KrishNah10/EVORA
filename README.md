# EVORA — Offline-First Agentic EV Journey Planner

EVORA is an offline-first, battery-aware, agentic electric vehicle (EV) journey-planning platform designed primarily for electric vehicles in India, combining a React Native Android mobile client with a Java 25 + Spring Boot 4.2.0 backend, Supabase Auth, Supabase PostgreSQL, Flyway migrations, and local SQLite offline persistence.

> **Project Status:**
> - **Frontend (`frontend/`):** React Native + Expo TypeScript baseline with the EVORA Design System, reusable UI components, and `StatusScreen` merged to `main` (PR #1).
> - **Backend (`backend/`):** Java 25 + Spring Boot 4.2.0 foundation, Docker Compose PostgreSQL 17 local setup, Supabase connectivity (PR #3), and **Phase 2 database layer**: Flyway `V1`–`V5` (9-table `evora` schema), JPA entities, owner-scoped repositories, least-privilege role model and Supabase provisioning runbook ([backend/docs/database/security/](backend/docs/database/security/README.md)), with 43 automated tests. Live Supabase provisioning is pending project-owner approval.

## Approved Architecture & Stack Summary

- **Mobile Client (`frontend/`):** React Native + Expo (TypeScript) targeting Android.
- **Offline Mobile Storage:** SQLite for offline-first journeys, vehicle profiles, cached charging data, and deferred sync queues.
- **Backend Platform (`backend/`):** Java 25 + Spring Boot 4.2.0 (Spring Web MVC, Spring Data JPA, Jakarta Bean Validation, Spring Boot Actuator, Maven Wrapper).
- **Authentication:** Supabase Auth (`auth.users`) with JWT validation in Spring Boot.
- **Cloud Database:** Supabase PostgreSQL (private `evora` schema accessed through Spring Boot).
- **Local Development Database:** PostgreSQL 17 via Docker Compose (`backend/compose.yaml`).
- **Database Migrations:** Flyway (`backend/src/main/resources/db/migration/`).

## Repository Structure

```text
EVORA/
├── frontend/          # React Native Android mobile client (Expo + TypeScript + Design System)
├── backend/           # Java 25 + Spring Boot 4.2.0 REST API, Flyway migrations, Docker Compose
│   └── docs/          # Backend database architecture & Supabase alignment (DATABASE_DESIGN.md)
├── docs/              # Shared project overview, tech stack, roadmap, and workflow documentation
├── .gitignore         # Monorepo ignore rules (.env* excluded, .env.example allowed)
└── README.md          # Project overview and current status
```

## Documentation Index

- [Project Overview](docs/PROJECT_OVERVIEW.md) — Product vision, India EV focus, offline-first scope, and freshness/confidence goals.
- [System Architecture](docs/SYSTEM_ARCHITECTURE.md) — High-level subsystem boundaries and offline-first principles.
- [Technology Stack](docs/TECH_STACK.md) — Approved frontend, backend, database, auth, and migration technologies.
- [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md) — Phase-gated delivery plan across frontend, backend, and database.
- [Team Workflow](docs/TEAM_WORKFLOW.md) — Two-developer Git branching, commit conventions, and verification standards.
- [Backend Database Design](backend/docs/DATABASE_DESIGN.md) — Normalized 9-entity `evora` schema, Supabase Auth alignment, security, and Flyway plan.
- [Database Security Runbook](backend/docs/database/security/README.md) — Role/schema provisioning, migration windows, auth FK step, rollbacks, and read-only audit.
- [Phase 2 Completion Report](backend/docs/PHASE_2_COMPLETION_REPORT.md) — Scope, verification evidence, and remaining owner actions.

## Quick Verification

- **Backend tests & build** (from `backend/` with `JAVA_HOME` set to JDK 25; Docker Desktop running for the PostgreSQL integration tests):
  ```powershell
  docker compose up -d --wait
  .\mvnw.cmd test
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
  ```
- **Frontend typecheck** (from `frontend/`):
  ```powershell
  npm run typecheck
  ```
