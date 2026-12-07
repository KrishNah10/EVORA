# EVORA — Technology Stack Specification

> **Status:** **Approved Architecture Stack.** Aligned across mobile frontend, Spring Boot backend, self-hosted identity (Keycloak), and local development tooling. Supabase was dropped in Phase 3; production hosting is not decided yet.

## 1. Approved Stack Overview

| Layer | Approved Technology | Role & Justification |
|---|---|---|
| **Mobile Frontend** | **React Native + Expo** (TypeScript, Android) | Cross-platform mobile codebase targeting Android for offline-first EV navigation, battery tracking, and journey recovery. |
| **Offline Mobile Persistence** | **SQLite** | Local on-device storage for offline journeys, vehicle profiles, cached charging station metadata, and outbound sync queues. |
| **Backend Runtime & API** | **Java 25 + Spring Boot 4.2.0** | Modular, strongly typed REST API backend using Spring Web MVC, Spring Data JPA, Jakarta Bean Validation, and Spring Boot Actuator, built via Maven Wrapper (`mvnw.cmd`). |
| **Authentication** | **Keycloak 26** (OpenID Connect, realm `evora`) | User identity, registration, login and JWT issuance (authorization code + PKCE for the mobile app); tokens validated by Spring Security on backend API requests. |
| **Database** | **PostgreSQL 17** | Hosts the private `evora` schema and enforces relational integrity. Local: Docker; production host to be decided. |
| **Database Migrations** | **Flyway** | Versioned, repeatable SQL schema migrations (`src/main/resources/db/migration/`) paired with Hibernate `ddl-auto: validate`. |
| **Local Development Services** | **Docker Compose** (`compose.yaml`) | PostgreSQL 17 (`evora_dev`, `pg_isready` healthcheck) and Keycloak (realm imported from `backend/keycloak/`), each with a persistent volume. |
| **Version Control** | **Git + GitHub** | Protected `main` baseline with `feature/*` branches, Conventional Commits, and PR verification gates. |

## 2. Architectural & Operational Alignment

### 2.1 Mobile Client: React Native Android + SQLite
- `frontend/` uses **React Native** (`0.88.1`) with **Expo** (`~58.1.1`) and **TypeScript** (`~6.0.3`), containing the EVORA Design System tokens (`src/theme/`), reusable UI components (`src/components/ui/`), and `StatusScreen`.
- Offline-first workflows persist user journeys, consumption logs, and cached station/route bundles in **SQLite** locally on Android, synchronizing with the Spring Boot backend when connectivity returns.

### 2.2 Backend: Java 25 + Spring Boot 4.2.0
- `backend/` runs on **OpenJDK 25.0.4** and **Spring Boot 4.2.0** using the **Maven Wrapper** (`mvnw` / `mvnw.cmd`).
- Environment profiles isolate database-free local smoke tests (`local` default profile) from PostgreSQL + Flyway execution (`dev` profile).
- All domain logic, battery-aware calculations, agentic recommendations, and backend sync reconciliation live inside the modular Spring Boot service.

### 2.3 Database & Auth: Keycloak + PostgreSQL 17 + Flyway
- **Keycloak** manages credentials and issues tokens; `evora.user_profiles.id` is the Keycloak user id (token `sub`), and the database stores no passwords or auth secrets.
- The `evora` schema remains private behind the Spring Boot API; `PUBLIC` has no access.
- **Flyway** manages `evora.*` schema DDL incrementally (`V1` creates the `evora` schema; `V2`–`V5` establish the 9-entity domain model; `V6` adds catalogue provenance, account-deletion tombstones and per-owner VIN uniqueness; `V7` seeds the verified Tata Motors / Mahindra battery-spec catalogue). Reference data is added only through new migrations.
- Local development uses **Docker PostgreSQL 17** (`postgres:17-alpine`) and **Keycloak 26.8.2** configured in `backend/compose.yaml`, with credentials supplied via gitignored `backend/.env`. No `SUPABASE_*` variable is read or kept.
- Account deletion uses Keycloak's built-in `delete_account` required action (application-initiated); the API never holds a Keycloak admin credential.
- Keycloak runs in `start-dev` mode locally only. A production Keycloak (`start`, TLS, real database, hostname) is part of the deferred hosting decision.
