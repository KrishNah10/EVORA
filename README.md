<p align="center">
  <img src="docs/assets/evora-banner.svg" alt="EVORA — Offline-first, battery-aware EV journey planning for India" width="100%">
</p>

<p align="center">
  <img src="docs/assets/evora-tagline.svg" alt="Plan the trip. Trust the battery. Keep going when the signal doesn't." width="720">
</p>

<p align="center">
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-080A08?style=for-the-badge&logo=openjdk&logoColor=B7FF00">
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring_Boot-4.2-080A08?style=for-the-badge&logo=springboot&logoColor=B7FF00">
  <img alt="PostgreSQL 17" src="https://img.shields.io/badge/PostgreSQL-17-080A08?style=for-the-badge&logo=postgresql&logoColor=B7FF00">
  <img alt="Keycloak" src="https://img.shields.io/badge/Keycloak-OIDC-080A08?style=for-the-badge&logo=keycloak&logoColor=B7FF00">
  <br>
  <img alt="React Native 0.88" src="https://img.shields.io/badge/React_Native-0.88-080A08?style=for-the-badge&logo=react&logoColor=B7FF00">
  <img alt="Expo SDK 58" src="https://img.shields.io/badge/Expo-SDK_58-080A08?style=for-the-badge&logo=expo&logoColor=B7FF00">
  <img alt="TypeScript 6" src="https://img.shields.io/badge/TypeScript-6-080A08?style=for-the-badge&logo=typescript&logoColor=B7FF00">
  <img alt="Flyway" src="https://img.shields.io/badge/Flyway-V1--V7-080A08?style=for-the-badge&logo=flyway&logoColor=B7FF00">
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

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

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

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 📍 Project Status

> EVORA is being built in **phase-gated** steps; nothing is marked done until it is verified. Phase 3 is **implemented and verified**, but not yet closed: the owner still has to merge it and approve migrating the local development database. Those actions are listed in the [Phase 3 handover](docs/PHASE_3_HANDOVER.md). Phase 4 has not started.

<p align="center">
  <img src="docs/assets/evora-phase-progress.svg" alt="Build progress: phases 0 to 2 done, phase 3 implemented and verified with owner actions pending, phases 4 to 6 planned" width="100%">
</p>

| Phase | Scope | Status |
|---|---|---|
| **0** | Repository, product scope, architecture decisions | ✅ Done |
| **1** | Spring Boot backend foundation · Docker PostgreSQL 17 · EVORA design system (mobile) | ✅ Done |
| **2** | 9-table domain schema · Flyway `V1`–`V5` · JPA entities and repositories · integration tests | ✅ Done ¹ |
| **3** | Keycloak (OpenID Connect) token validation · owner-scoped REST APIs · verified battery-spec catalogue · account deletion | 🟢 Implemented and verified; owner actions pending ² |
| **4** | Offline SQLite sync · mobile ↔ API integration | ⏳ Planned |
| **5** | Battery intelligence · telemetry · agentic recommendations | ⏳ Planned |
| **6** | End-to-end verification and production hardening | ⏳ Planned |

<sub>² Auth, profile, vehicle, battery-spec, station-discovery, journey/route, charging-session, battery-reading and account-deletion APIs are built and tested: 153 automated tests, plus a live run against real Keycloak (51/51 flow checks, 20/20 deletion checks). Flyway `V7` seeds 30 verified Tata Motors and Mahindra battery specs with their sources. Owner actions still open (merging, migrating the local development database to `V7`, removing a leftover container): see the [Phase 3 handover](docs/PHASE_3_HANDOVER.md).</sub>

<sub>¹ Phase 2 originally targeted Supabase. EVORA has since moved to self-hosted PostgreSQL 17 and Keycloak; the schema is unchanged. Where production runs is still to be decided.</sub>

### What exists today

- ✅ **Backend:** Spring Boot 4.2 on Java 25. It has a health API, `dev` / `local` profiles, Flyway migrations for the full domain, 11 JPA entities, and 11 repositories. User-owned repositories can **only** read the requesting user's rows.
- ✅ **Database:** 11 tables in a private `evora` schema on PostgreSQL 17 (Docker). Composite foreign keys make cross-user references impossible, and deleting a user profile cascades through all of that user's data.
- ✅ **Sign-in:** a local Keycloak realm (`evora`) for registration and login; the mobile client uses the authorization code flow with PKCE.
- ✅ **Mobile:** an Expo + TypeScript app with the EVORA design system (tokens, `AppButton`, `AppCard`, `AppBadge`, `AppText`) and a status screen.
- ✅ **API (Phase 3):** Keycloak access-token validation, `/api/v1/me`, owner-scoped vehicle CRUD, a verified battery-spec catalogue with sources (30 Tata Motors and Mahindra variants), charging-station search, journeys with status lifecycle and versioned route snapshots, charging sessions, batched battery readings with safe retries, two-step account deletion (EVORA data, then Keycloak's own `delete_account`), a 1 MiB request-size cap, problem-details errors, OpenAPI document.
- ⏳ **Not built yet:** route computation, charging-stop optimisation, offline corridors, the AI co-pilot, and the mobile ↔ API integration. The mobile app does **not** call the API yet. These are the phases ahead.

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🏗 Architecture

```mermaid
flowchart LR
    subgraph Mobile["📱 Mobile app · React Native + Expo"]
        UI["EVORA design system"]
        SQLite[("SQLite<br/>offline journeys · sync queue")]
    end

    Auth["🔑 Keycloak<br/>realm evora · issues JWTs"]
    subgraph PG["🗄 PostgreSQL 17"]
        Evora[("private schema<br/>evora.*")]
    end

    subgraph Backend["⚙️ Backend · Spring Boot 4.2 · Java 25"]
        API["REST /api/v1"]
        Domain["Domain services"]
        Repo["Owner-scoped<br/>JPA repositories"]
    end

    UI -- "sign in (OIDC + PKCE)" --> Auth
    UI -- "HTTPS + Bearer JWT" --> API
    API -. "JWKS (public keys)" .-> Auth
    API --> Domain --> Repo
    Repo -- "JDBC" --> Evora
    UI <--> SQLite
```

**Key decisions**

- **The database is reachable only through the API.** The mobile app talks only to Spring Boot and never holds database credentials.
- **Identity belongs to Keycloak.** EVORA's database stores no passwords. `evora.user_profiles.id` *is* the token's `sub` (the Keycloak user id); the profile is created on the first authenticated request.
- **Tokens are checked offline.** The API verifies signatures with Keycloak's published public keys and requires the `evora-api` audience, so ID tokens and tokens for other clients are refused.
- **Flyway owns every schema change.** Hibernate only *validates* the mapping, and startup fails on any drift.

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🗄 Data Model

Nine domain tables, plus two supporting tables (`vehicle_battery_spec_sources` for catalogue provenance and `deleted_accounts` for deletion tombstones), designed for offline sync from day one: client-generated UUID keys, UTC `timestamptz`, `sync_version`, and soft-delete tombstones.

```mermaid
erDiagram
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
| `user_profiles` | Preferences (units, currency, timezone); id = Keycloak user id | the user |
| `vehicle_battery_specs` · `vehicle_battery_spec_sources` | Shared EV catalogue (capacity, range with its test cycle, charge rates, connectors) and the public source of every value | shared |
| `vehicles` | A user's EV, reserve and target SoC, telemetry capability | the user |
| `charging_stations` · `charging_connectors` | Charger catalog with availability **source and freshness** | shared |
| `journeys` · `journey_routes` | Trips, route snapshots, predicted energy and arrival SoC | the user |
| `charging_sessions` | Charging events: energy, power, cost in INR | the user |
| `battery_consumption_records` | SoC / SoH / Wh-per-km time series | the user |
| `deleted_accounts` | Subject id and time of each deleted account, so tokens issued earlier are refused | none (opaque id only) |

Full column-level specification: **[DATABASE_DESIGN.md](backend/docs/DATABASE_DESIGN.md)**.

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🛡 Security by Design

What the API guarantees:

- 🎫 **Every `/api/v1` call needs a valid Keycloak access token**: signature from the realm's keys (RS256/ES256 only), issuer, `evora-api` audience, expiry, and a UUID subject. Without a configured key set the API rejects every token.
- 👤 **The user id comes only from the token.** Another user's record returns 404, exactly like a missing one. Another account's VIN is neither revealed nor blocked.
- 🗑 **Deletion is immediate and final.** `DELETE /api/v1/me?confirm=true` erases the user's EVORA data in one transaction; any token issued before then gets `403 Account deleted`. The app then removes the sign-in account through Keycloak's own `delete_account` flow ([details](docs/ACCOUNT_DELETION.md)).
- 📦 **Bounded requests.** Bodies over 1 MiB are refused with `413`; batch uploads are capped at 500 readings.

What the database itself guarantees, independent of application code:

- 🔐 **No cross-tenant links.** Composite foreign keys such as `(user_id, vehicle_id) → vehicles(user_id, id)` make it impossible to attach a journey, charging session or battery reading to another user's vehicle, journey or route.
- 🧹 **Clean account deletion.** Deleting a user's profile cascades through all of their EVORA data; shared catalogs are untouched.
- 🧾 **History survives catalog changes.** Removing a station or journey keeps sessions and readings, and clears only the stale link.
- 🙈 **No secrets in Git.** All credentials come from a gitignored `.env`; only sanitised `.env.example` templates are committed.

Locally, one login (`evora_app`) owns the schema and runs both Flyway and the app. Separate migration and runtime roles return as part of production hardening, once the production host is chosen.

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🧰 Tech Stack

| Layer | Technology |
|---|---|
| Mobile | React Native 0.88 · Expo SDK 58 · TypeScript 6 · SQLite (planned) |
| Backend | Java 25 · Spring Boot 4.2 (Web MVC, Data JPA, Validation, Actuator) · Maven Wrapper |
| Database | PostgreSQL 17 (Docker); production hosting to be decided |
| Auth | Keycloak 26 (OpenID Connect, realm `evora`); Spring Security resource server validates its JWTs |
| Migrations | Flyway 12 |
| Testing | JUnit 5 · Spring Boot Test · MockMvc · AssertJ · Testcontainers (PostgreSQL 17) |

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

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
                                     # optional: KEYCLOAK_ADMIN_PASSWORD for the Keycloak admin console

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

docker compose up -d --wait          # PostgreSQL 17 on :5432, Keycloak on :8081 (realm "evora")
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
| `dev` | Local Docker PostgreSQL and Keycloak; Flyway runs on startup |

### Mobile app

```powershell
cd frontend
npm ci
npm run typecheck
npx expo start
```

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🧪 Testing

```powershell
cd backend
.\mvnw.cmd -B clean verify
```

**153 tests** (0 failures, 0 skipped). The integration tests start throwaway PostgreSQL 17 containers set up like `compose.yaml` and sign test tokens with an in-memory key. They never touch your local development database or Keycloak.

| Suite | Proves |
|---|---|
| `MigrationIntegrationTest` | Migrations apply in order and build exactly the expected schema |
| `ReferentialIntegrityIntegrationTest` | Cross-user references are rejected; cascades and history preservation behave correctly |
| `RepositoryIntegrationTest` | All 9 entities round-trip; every user-owned read is scoped to its owner |
| `ApiSecurityIntegrationTest` · `CorsConfiguredIntegrationTest` | Only valid access tokens get in; 11 kinds of bad token are rejected; hardened headers and CORS |
| `ProfileApiIntegrationTest` · `VehicleApiIntegrationTest` | Users only ever see and change their own data; validation and conflicts return clean errors |
| `StationApiIntegrationTest` · `JourneyApiIntegrationTest` | Station search filters and limits; journeys follow the status lifecycle, stay private, and keep one selected route |
| `ChargingSessionApiIntegrationTest` · `BatteryRecordApiIntegrationTest` | Sessions follow their status rules and only link to the user's own records; battery uploads are atomic and safe to retry |
| `ApiErrorHandlingIntegrationTest` | Malformed input and unexpected failures return clean problem details that leak nothing internal |
| `CatalogAndUpgradeMigrationIntegrationTest` · `BatterySpecCatalogApiIntegrationTest` | Every catalogue row is traceable to a source, nothing is estimated, duplicates are refused, and a populated `V5` database upgrades to `V7` intact |
| `AccountDeletionApiIntegrationTest` | Deletion erases everything the user owns and nothing else, needs confirmation, is idempotent, rolls back fully on failure, and locks out earlier tokens |
| `RequestSizeLimitIntegrationTest` · `RequestSizeLimitFilterTest` | Oversized bodies are refused with `413`, declared or streamed |

A live end-to-end harness (`backend/e2e/Run-Phase3E2E.ps1`) also runs the API against real Keycloak and PostgreSQL containers.

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🗺 Roadmap

```mermaid
flowchart LR
    P0["✅ 0<br/>Foundation"] --> P1["✅ 1<br/>Backend +<br/>design system"] --> P2["✅ 2<br/>Data layer +<br/>security"] --> P3["🟢 3<br/>Auth + REST APIs"] --> P4["⏳ 4<br/>Offline sync"] --> P5["⏳ 5<br/>Battery intelligence<br/>+ AI co-pilot"] --> P6["⏳ 6<br/>Hardening"]
    style P0 fill:#B7FF00,color:#080A08,stroke:#B7FF00
    style P1 fill:#B7FF00,color:#080A08,stroke:#B7FF00
    style P2 fill:#B7FF00,color:#080A08,stroke:#B7FF00
```

Details and acceptance criteria: **[DEVELOPMENT_ROADMAP.md](docs/DEVELOPMENT_ROADMAP.md)**.

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 📂 Repository Tour

```text
EVORA/
├── backend/                         Spring Boot API
│   ├── src/main/java/.../entity/    9 JPA entities + 18 domain enums
│   ├── src/main/java/.../repository/  owner-scoped Spring Data repositories
│   ├── src/main/resources/db/migration/  Flyway V1–V7
│   ├── docs/                        database design, Phase 2 report, archived Supabase cleanup
│   ├── keycloak/evora-realm.json    local Keycloak realm (imported on first start)
│   └── compose.yaml                 local PostgreSQL 17 + Keycloak
├── frontend/                        React Native + Expo app
│   └── src/{theme,components/ui,screens}  EVORA design system
└── docs/                            product, architecture, stack, roadmap, workflow
```

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 📚 Documentation

| Document | What's inside |
|---|---|
| [Project Overview](docs/PROJECT_OVERVIEW.md) | Problem, personas, pilot region, charger-data confidence model |
| [Technology Stack](docs/TECH_STACK.md) | The approved stack (authoritative) |
| [System Architecture](docs/SYSTEM_ARCHITECTURE.md) | Phase 0 product architecture and ADRs. *Its backend runtime section predates the Spring Boot decision; [Tech Stack](docs/TECH_STACK.md) takes precedence.* |
| [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md) | Phase-by-phase plan and status |
| [Team Workflow](docs/TEAM_WORKFLOW.md) | Branching, commit conventions, verification gates |
| [Database Design](backend/docs/DATABASE_DESIGN.md) | Every table, column, constraint and index |
| [Archived Supabase cleanup](backend/docs/archive/supabase/README.md) | Removing what was provisioned in the former Supabase project |
| [Phase 2 Completion Report](backend/docs/PHASE_2_COMPLETION_REPORT.md) | What was delivered, and the evidence |
| [Phase 3 Handover](docs/PHASE_3_HANDOVER.md) | Phase 3 evidence, security review, owner actions, Phase 4 handover and production requirements |
| [Account Deletion](docs/ACCOUNT_DELETION.md) | Deletion policy, the two-step flow, partial failures and what is retained |
| [Battery-Spec Catalogue](docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md) | Every catalogue row, its sources, the on-hold rows and excluded models |
| [Backend README](backend/README.md) | Profiles, sign-in, API, commands, troubleshooting |

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 🤝 Contributing

1. Branch from `main`: `feature/<scope>-<description>`, `fix/...` or `docs/...`.
2. Use [Conventional Commits](https://www.conventionalcommits.org/): `feat(backend): ...`, `docs(database): ...`.
3. Before opening a PR, run `.\mvnw.cmd verify` (backend) and `npm run typecheck` (mobile).
4. Change the schema **only** through a new Flyway migration. Never edit an applied one.
5. Never commit `.env` files, keys or credentials.

Full standards: [TEAM_WORKFLOW.md](docs/TEAM_WORKFLOW.md).

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

## 👥 Team

<p align="center">
  <img src="docs/assets/evora-team.svg" alt="Built by Karteya Reddy and Krishna Priya" width="100%">
</p>

<p align="center"><img src="docs/assets/evora-divider.svg" alt="" width="100%"></p>

<p align="center">
  <sub>Built for the drivers who take the long way, from the Kerala coast to the Western Ghats and beyond. ⚡</sub>
</p>
