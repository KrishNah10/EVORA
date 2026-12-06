<p align="center">
  <img src="docs/assets/evora-banner.svg" alt="EVORA — Offline-first, battery-aware EV journey planning for India" width="100%">
</p>

<p align="center">
  <strong>Plan the trip. Trust the battery. Keep going when the signal doesn't.</strong>
</p>

<p align="center">
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-080A08?style=for-the-badge&logo=openjdk&logoColor=B7FF00">
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring_Boot-4.2-080A08?style=for-the-badge&logo=springboot&logoColor=B7FF00">
  <img alt="PostgreSQL 17" src="https://img.shields.io/badge/PostgreSQL-17-080A08?style=for-the-badge&logo=postgresql&logoColor=B7FF00">
  <img alt="Supabase" src="https://img.shields.io/badge/Supabase-Auth_%2B_Postgres-080A08?style=for-the-badge&logo=supabase&logoColor=B7FF00">
  <br>
  <img alt="React Native 0.88" src="https://img.shields.io/badge/React_Native-0.88-080A08?style=for-the-badge&logo=react&logoColor=B7FF00">
  <img alt="Expo SDK 58" src="https://img.shields.io/badge/Expo-SDK_58-080A08?style=for-the-badge&logo=expo&logoColor=B7FF00">
  <img alt="TypeScript 6" src="https://img.shields.io/badge/TypeScript-6-080A08?style=for-the-badge&logo=typescript&logoColor=B7FF00">
  <img alt="Flyway" src="https://img.shields.io/badge/Flyway-V1--V5-080A08?style=for-the-badge&logo=flyway&logoColor=B7FF00">
</p>

<p align="center">
  <a href="#-why-evora">Why EVORA</a> ·
  <a href="#-project-status">Status</a> ·
  <a href="#-architecture">Architecture</a> ·
  <a href="#-data-model">Data Model</a> ·
  <a href="#-security-by-design">Security</a> ·
  <a href="#-quick-start">Quick Start</a> ·
  <a href="#-testing">Testing</a> ·
  <a href="#-roadmap">Roadmap</a> ·
  <a href="#-documentation">Docs</a>
</p>

---

## ⚡ Why EVORA

Electric vehicles are spreading fast across India, but long trips are still hard. Charging networks are fragmented and their uptime varies. Connector standards differ. Ghat roads drain batteries faster than flat highways. And mobile coverage disappears exactly where you need it most.

Most navigation apps treat an EV like a petrol car with a smaller tank and assume you are always online. **EVORA is built the other way around:**

| | Principle | What it means for the driver |
|---|---|---|
| 🔋 | **Battery math is deterministic** | State-of-charge and range come from physics-based, test-vector-verified calculations, never from an AI guess. The AI co-pilot only explains and suggests. |
| 📴 | **Offline first** | The trip corridor, chargers, and backup chargers are cached before you leave. If the signal drops, the app still knows which charger you can reach. |
| 🟢 | **Honest charger data** | Every station carries its source and freshness. Stale data is never shown as "live". |
| 🔒 | **Private by default** | Core planning works without an account. Sync is opt-in. |
| 🇮🇳 | **Built for Indian EVs** | 2W, 3W, 4W and commercial categories; CCS2, Type 2, Bharat AC-001/DC-001 and IS 17017 connectors; Kerala is the initial pilot region. |

---

## 📍 Project Status

> EVORA is being built in **phase-gated** steps; nothing is marked done until it is verified. The current milestone is **Phase 2, complete** ([PR #4](https://github.com/KrishNah10/EVORA/pull/4)).

| Phase | Scope | Status |
|---|---|---|
| **0** | Repository, product scope, architecture decisions | ✅ Done |
| **1** | Spring Boot backend foundation · Docker PostgreSQL 17 · EVORA design system (mobile) | ✅ Done |
| **2** | 9-table domain schema · Flyway `V1`–`V5` · JPA entities and repositories · least-privilege database security · 43 automated tests | ✅ Done ¹ |
| **3** | Supabase Auth JWT validation · owner-scoped REST APIs | 🚧 In progress ² |
| **4** | Offline SQLite sync · mobile ↔ API integration | ⏳ Planned |
| **5** | Battery intelligence · telemetry · agentic recommendations | ⏳ Planned |
| **6** | End-to-end verification and production hardening | ⏳ Planned |

<sub>² Auth, profile, vehicle and battery-spec APIs are built and tested (82 tests); stations, journeys, sessions and consumption APIs are next.</sub>

<sub>¹ Fully verified locally and on Supabase's PostgreSQL 17.12 image. Running the provisioning on the live Supabase project is a separate step that the project owner approves; see the [security runbook](backend/docs/database/security/README.md).</sub>

### What exists today

- ✅ **Backend:** Spring Boot 4.2 on Java 25. It has a health API, `dev` / `supabase` / `migrate` / `local` profiles, Flyway migrations for the full domain, 9 JPA entities, and 9 repositories. User-owned repositories can **only** read the requesting user's rows.
- ✅ **Database:** 9 tables in a private `evora` schema. Composite foreign keys make cross-user references impossible, and deleting a user cascades from Supabase Auth.
- ✅ **Security:** separate migration and runtime database roles, a migration-window procedure, rollback scripts, and a read-only audit (27/27 checks pass in rehearsal).
- ✅ **Mobile:** an Expo + TypeScript app with the EVORA design system (tokens, `AppButton`, `AppCard`, `AppBadge`, `AppText`) and a status screen.
- ✅ **API (Phase 3, step 1):** Supabase JWT validation, `/api/v1/me`, owner-scoped vehicle CRUD, battery-spec catalog, problem-details errors, OpenAPI document.
- ⏳ **Not built yet:** station/journey/session APIs, routing, charging-stop optimisation, offline corridors, the AI co-pilot, and the mobile ↔ API integration. These are the phases ahead.

---

## 🏗 Architecture

```mermaid
flowchart LR
    subgraph Mobile["📱 Mobile app · React Native + Expo"]
        UI["EVORA design system"]
        SQLite[("SQLite<br/>offline journeys · sync queue")]
    end

    subgraph Supabase["☁️ Supabase"]
        Auth["Supabase Auth<br/>(issues JWTs)"]
        subgraph PG["PostgreSQL 17"]
            AuthUsers[("auth.users")]
            Evora[("private schema<br/>evora.*")]
        end
    end

    subgraph Backend["⚙️ Backend · Spring Boot 4.2 · Java 25"]
        API["REST /api/v1"]
        Domain["Domain services"]
        Repo["Owner-scoped<br/>JPA repositories"]
    end

    UI -- "sign in" --> Auth
    UI -- "HTTPS + Bearer JWT" --> API
    API --> Domain --> Repo
    Repo -- "evora_app_runtime<br/>(DML only)" --> Evora
    Evora -.->|"FK · ON DELETE CASCADE"| AuthUsers
    UI <--> SQLite
```

**Key decisions**

- **The `evora` schema is never exposed** through Supabase's auto-generated Data API. The mobile app talks only to Spring Boot and never holds database credentials.
- **Identity belongs to Supabase Auth.** EVORA stores no passwords. `evora.user_profiles.id` *is* `auth.users.id`.
- **Migrations and runtime use different database logins.** The app's login cannot change the schema; the migration login is time-boxed and closed by default.
- **Flyway owns every schema change.** Hibernate only *validates* the mapping, and startup fails on any drift.

---

## 🗄 Data Model

Nine normalised tables, designed for offline sync from day one: client-generated UUID keys, UTC `timestamptz`, `sync_version`, and soft-delete tombstones.

```mermaid
erDiagram
    AUTH_USERS ||--|| USER_PROFILES : "is"
    USER_PROFILES ||--o{ VEHICLES : owns
    VEHICLE_BATTERY_SPECS ||--o{ VEHICLES : specifies
    USER_PROFILES ||--o{ JOURNEYS : plans
    VEHICLES ||--o{ JOURNEYS : "drives"
    JOURNEYS ||--o{ JOURNEY_ROUTES : "has"
    CHARGING_STATIONS ||--|{ CHARGING_CONNECTORS : provides
    VEHICLES ||--o{ CHARGING_SESSIONS : charges
    JOURNEYS |o--o{ CHARGING_SESSIONS : "stops at"
    CHARGING_CONNECTORS |o--o{ CHARGING_SESSIONS : supplies
    VEHICLES ||--o{ BATTERY_CONSUMPTION_RECORDS : logs
    JOURNEY_ROUTES |o--o{ BATTERY_CONSUMPTION_RECORDS : evaluates
```

| Table | Holds | Owned by |
|---|---|---|
| `user_profiles` | Preferences (units, currency, timezone) | the user (1 : 1 with `auth.users`) |
| `vehicle_battery_specs` | Shared EV catalog: capacity, efficiency, charge rates, connectors | shared |
| `vehicles` | A user's EV, reserve and target SoC, telemetry capability | the user |
| `charging_stations` · `charging_connectors` | Charger catalog with availability **source and freshness** | shared |
| `journeys` · `journey_routes` | Trips, route snapshots, predicted energy and arrival SoC | the user |
| `charging_sessions` | Charging events: energy, power, cost in INR | the user |
| `battery_consumption_records` | SoC / SoH / Wh-per-km time series | the user |

Full column-level specification: **[DATABASE_DESIGN.md](backend/docs/DATABASE_DESIGN.md)**.

---

## 🛡 Security by Design

```mermaid
flowchart TB
    subgraph Roles["Database roles"]
        M["<b>evora_migrator</b><br/>owns the schema · Flyway only<br/>login closed outside migration windows"]
        R["<b>evora_app_runtime</b><br/>SELECT · INSERT · UPDATE · DELETE only<br/>no DDL · no auth schema · no Flyway history"]
    end
    M -- "CREATE / ALTER" --> S[("evora schema")]
    R -- "row access" --> S
    X["anon · authenticated<br/>(Supabase Data API)"]:::denied -.->|"no access"| S
    classDef denied stroke:#FF647C,stroke-dasharray:4 4
```

What the database itself guarantees, independent of application code:

- 🔐 **No cross-tenant links.** Composite foreign keys such as `(user_id, vehicle_id) → vehicles(user_id, id)` make it impossible to attach a journey, charging session or battery reading to another user's vehicle, journey or route.
- 🧹 **Clean account deletion.** Deleting a user in Supabase Auth cascades through all of their EVORA data; shared catalogs are untouched.
- 🧾 **History survives catalog changes.** Removing a station or journey keeps sessions and readings, and clears only the stale link.
- 🔎 **Auditable.** A read-only audit script ([`verify_readonly.sql`](backend/docs/database/security/cloud/verify_readonly.sql)) checks roles, grants, ownership, default privileges and constraints, reporting PASS / FAIL / N/A for each.
- 🙈 **No secrets in Git.** All credentials come from a gitignored `.env`; only sanitised `.env.example` templates are committed.

---

## 🧰 Tech Stack

| Layer | Technology |
|---|---|
| Mobile | React Native 0.88 · Expo SDK 58 · TypeScript 6 · SQLite (planned) |
| Backend | Java 25 · Spring Boot 4.2 (Web MVC, Data JPA, Validation, Actuator) · Maven Wrapper |
| Database | PostgreSQL 17: Docker locally, Supabase in the cloud (Session Pooler, TLS `require`) |
| Auth | Supabase Auth: JWT validation in Spring Security (Phase 3) |
| Migrations | Flyway 12 with a post-migration hardening callback |
| Testing | JUnit 5 · Spring Boot Test · MockMvc · AssertJ · Testcontainers (PostgreSQL 17) |

---

## 🚀 Quick Start

### Prerequisites

| Tool | Version |
|---|---|
| JDK | **25** (e.g. Android Studio's bundled JBR) |
| Docker Desktop | running |
| Node.js | **22 LTS** |

### Backend

```powershell
cd backend
Copy-Item .env.example .env          # then set POSTGRES_PASSWORD and DB_PASSWORD (same value)

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

docker compose up -d --wait          # PostgreSQL 17 on localhost:5432
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Then check that it's running:

```powershell
curl http://localhost:8080/api/v1/health      # {"status":"UP","application":"EVORA Backend"}
curl http://localhost:8080/actuator/health    # {"status":"UP",...}
```

| Profile | Use it for |
|---|---|
| *(none)* → `local` | Smoke-testing without a database |
| `dev` | Local Docker PostgreSQL; Flyway runs on startup |
| `migrate` | One-off migration job: Flyway only, then exit |
| `supabase` | Cloud database through the Session Pooler; Flyway **off** by default |

### Mobile app

```powershell
cd frontend
npm ci
npm run typecheck
npx expo start
```

---

## 🧪 Testing

```powershell
cd backend
.\mvnw.cmd verify
```

**82 tests.** The integration tests start throwaway PostgreSQL 17 containers that use the same production role model: Flyway migrates as `evora_migrator`, and the app runs as `evora_app_runtime`. They never touch your local development database.

| Suite | Proves |
|---|---|
| `MigrationAndRoleSecurityIntegrationTest` | Migrations apply in order; the runtime role has exactly row-level access and nothing more |
| `ReferentialIntegrityIntegrationTest` | Cross-user references are rejected; cascades and history preservation behave correctly |
| `RepositoryIntegrationTest` | All 9 entities round-trip; every user-owned read is scoped to its owner |
| `MigrateProfileIntegrationTest` | The migration job runs without opening any application connection |
| `ApiSecurityIntegrationTest` · `CorsConfiguredIntegrationTest` | Only valid Supabase tokens get in; 11 kinds of bad token are rejected; hardened headers and CORS |
| `ProfileApiIntegrationTest` · `VehicleApiIntegrationTest` | Users only ever see and change their own data; validation and conflicts return clean errors |

---

## 🗺 Roadmap

```mermaid
flowchart LR
    P0["✅ 0<br/>Foundation"] --> P1["✅ 1<br/>Backend +<br/>design system"] --> P2["✅ 2<br/>Data layer +<br/>security"] --> P3["⏳ 3<br/>Auth + REST APIs"] --> P4["⏳ 4<br/>Offline sync"] --> P5["⏳ 5<br/>Battery intelligence<br/>+ AI co-pilot"] --> P6["⏳ 6<br/>Hardening"]
    style P0 fill:#B7FF00,color:#080A08,stroke:#B7FF00
    style P1 fill:#B7FF00,color:#080A08,stroke:#B7FF00
    style P2 fill:#B7FF00,color:#080A08,stroke:#B7FF00
```

Details and acceptance criteria: **[DEVELOPMENT_ROADMAP.md](docs/DEVELOPMENT_ROADMAP.md)**.

---

## 📂 Repository Tour

```text
EVORA/
├── backend/                         Spring Boot API
│   ├── src/main/java/.../entity/    9 JPA entities + 18 domain enums
│   ├── src/main/java/.../repository/  owner-scoped Spring Data repositories
│   ├── src/main/resources/db/migration/  Flyway V1–V5 + afterMigrate callback
│   ├── docs/                        database design, Supabase setup, Phase 2 report
│   │   └── database/security/       provisioning, rollback and audit SQL (cloud + local)
│   └── compose.yaml                 local PostgreSQL 17
├── frontend/                        React Native + Expo app
│   └── src/{theme,components/ui,screens}  EVORA design system
└── docs/                            product, architecture, stack, roadmap, workflow
```

---

## 📚 Documentation

| Document | What's inside |
|---|---|
| [Project Overview](docs/PROJECT_OVERVIEW.md) | Problem, personas, pilot region, charger-data confidence model |
| [Technology Stack](docs/TECH_STACK.md) | The approved stack (authoritative) |
| [System Architecture](docs/SYSTEM_ARCHITECTURE.md) | Phase 0 product architecture and ADRs. *Its backend runtime section predates the Spring Boot decision; [Tech Stack](docs/TECH_STACK.md) takes precedence.* |
| [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md) | Phase-by-phase plan and status |
| [Team Workflow](docs/TEAM_WORKFLOW.md) | Branching, commit conventions, verification gates |
| [Database Design](backend/docs/DATABASE_DESIGN.md) | Every table, column, constraint and index |
| [Supabase Setup](backend/docs/SUPABASE_SETUP.md) | Connection, SSL and environment variables |
| [Database Security Runbook](backend/docs/database/security/README.md) | Roles, migration windows, rollbacks, audit |
| [Phase 2 Completion Report](backend/docs/PHASE_2_COMPLETION_REPORT.md) | What was delivered, and the evidence |
| [Backend README](backend/README.md) | Profiles, commands, troubleshooting |

---

## 🤝 Contributing

1. Branch from `main`: `feature/<scope>-<description>`, `fix/...` or `docs/...`.
2. Use [Conventional Commits](https://www.conventionalcommits.org/): `feat(backend): ...`, `docs(database): ...`.
3. Before opening a PR, run `.\mvnw.cmd verify` (backend) and `npm run typecheck` (mobile).
4. Change the schema **only** through a new Flyway migration. Never edit an applied one.
5. Never commit `.env` files, keys or credentials.

Full standards: [TEAM_WORKFLOW.md](docs/TEAM_WORKFLOW.md).

---

<p align="center">
  <sub>Built for the drivers who take the long way, from the Kerala coast to the Western Ghats and beyond. ⚡</sub>
</p>
