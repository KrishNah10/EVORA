# EVORA — Technology Stack Specification

> **Status:** **Approved Architecture Stack.** Aligned across mobile frontend, Spring Boot backend, Supabase cloud services, and local development tooling.

## 1. Approved Stack Overview

| Layer | Approved Technology | Role & Justification |
|---|---|---|
| **Mobile Frontend** | **React Native + Expo** (TypeScript, Android) | Cross-platform mobile codebase targeting Android for offline-first EV navigation, battery tracking, and journey recovery. |
| **Offline Mobile Persistence** | **SQLite** | Local on-device storage for offline journeys, vehicle profiles, cached charging station metadata, and outbound sync queues. |
| **Backend Runtime & API** | **Java 25 + Spring Boot 4.2.0** | Modular, strongly typed REST API backend using Spring Web MVC, Spring Data JPA, Jakarta Bean Validation, and Spring Boot Actuator, built via Maven Wrapper (`mvnw.cmd`). |
| **Authentication** | **Supabase Auth** (`auth.users`) | Managed user identity, authentication, and JWT issuance; validated by Spring Security on backend API requests. |
| **Cloud Database** | **Supabase PostgreSQL** | Managed PostgreSQL hosting the private `evora` schema, enforcing relational integrity and referencing `auth.users(id)` via `evora.user_profiles`. |
| **Database Migrations** | **Flyway** | Versioned, repeatable SQL schema migrations (`src/main/resources/db/migration/`) paired with Hibernate `ddl-auto: validate`. |
| **Local Development Database** | **Docker PostgreSQL 17** (`compose.yaml`) | Reproducible local `evora_dev` PostgreSQL 17 instance with persistent Docker volume and `pg_isready` healthchecks. |
| **Version Control** | **Git + GitHub** | Protected `main` baseline with `feature/*` branches, Conventional Commits, and PR verification gates. |

## 2. Architectural & Operational Alignment

### 2.1 Mobile Client: React Native Android + SQLite
- `frontend/` uses **React Native** (`0.88.1`) with **Expo** (`~58.1.1`) and **TypeScript** (`~6.0.3`), containing the EVORA Design System tokens (`src/theme/`), reusable UI components (`src/components/ui/`), and `StatusScreen`.
- Offline-first workflows persist user journeys, consumption logs, and cached station/route bundles in **SQLite** locally on Android, synchronizing with the Spring Boot backend when connectivity returns.

### 2.2 Backend: Java 25 + Spring Boot 4.2.0
- `backend/` runs on **OpenJDK 25.0.4** and **Spring Boot 4.2.0** using the **Maven Wrapper** (`mvnw` / `mvnw.cmd`).
- Environment profiles isolate database-free local smoke tests (`local` default profile) from PostgreSQL + Flyway execution (`dev` profile).
- All domain logic, battery-aware calculations, agentic recommendations, and backend sync reconciliation live inside the modular Spring Boot service.

### 2.3 Database & Auth: Supabase Auth + Supabase PostgreSQL + Flyway + Docker PostgreSQL 17
- **Supabase Auth** manages credentials and authentication tokens; `evora.user_profiles` links 1:1 to `auth.users(id)` without duplicating passwords or auth secrets.
- The `evora` schema remains private behind the Spring Boot API (excluded from direct Supabase Data API exposure).
- **Flyway** manages `evora.*` schema DDL incrementally (`V1` creates the `evora` schema; `V2`–`V5` will establish the 9-entity domain model).
- Local development uses **Docker PostgreSQL 17** (`postgres:17-alpine`) configured in `backend/compose.yaml` with credentials supplied via gitignored `backend/.env`.
