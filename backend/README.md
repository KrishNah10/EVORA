# EVORA Backend

Backend service for **EVORA — Offline-First Agentic EV Journey Planner**, providing REST APIs for EV journey planning, battery-aware routing, charging station discovery, vehicle telemetry integration, and offline-first synchronization.

## Technology Stack

- **Language:** Java 25 (JDK 25.0.4)
- **Framework:** Spring Boot 4.2.0
- **Build Tool:** Maven Wrapper (`mvnw.cmd` / `mvnw`, Apache Maven 3.10.2)
- **Database:** PostgreSQL 17 (`postgres:17-alpine` via Docker Compose)
- **Database Migrations:** Flyway (`spring-boot-starter-flyway`, `flyway-database-postgresql`)
- **Modules:**
  - Spring Web MVC (`spring-boot-starter-webmvc`)
  - Spring Data JPA (`spring-boot-starter-data-jpa`)
  - PostgreSQL JDBC Driver (`org.postgresql:postgresql`)
  - Jakarta Bean Validation (`spring-boot-starter-validation`)
  - Spring Boot Actuator (`spring-boot-starter-actuator`)
- **Testing:** JUnit 5, Spring Boot Test, MockMvc, AssertJ

## Folder Structure

```text
backend/
├── docs/
│   ├── DATABASE_DESIGN.md            # 9-entity model, constraints, implementation notes
│   ├── SUPABASE_SETUP.md             # Supabase project, Session Pooler, SSL, env vars
│   └── database/security/            # Role/schema provisioning runbook + tested SQL (cloud & local)
│       ├── README.md
│       ├── cloud/                    # step3_provision, p001 auth FK, rollbacks, verify_readonly
│       └── local/                    # init/ (mounted by compose.yaml), privileged/ (p001-local)
├── src/
│   ├── main/
│   │   ├── java/com/evora/backend/
│   │   │   ├── controller/           # HealthController
│   │   │   ├── dto/                  # HealthResponse
│   │   │   ├── entity/               # 9 JPA entities, BaseEntity, SyncableEntity
│   │   │   │   └── enums/            # 18 enums persisted as CHECK-constrained VARCHAR
│   │   │   ├── repository/           # 9 Spring Data repositories (user-owned = owner-scoped only)
│   │   │   ├── service/              # HealthService
│   │   │   └── EvoraBackendApplication.java
│   │   └── resources/
│   │       ├── db/migration/         # V1..V5 + afterMigrate.sql callback
│   │       ├── application.yml       # common + default "local" profile (no database)
│   │       ├── application-dev.yml   # local Docker PostgreSQL 17
│   │       ├── application-supabase.yml
│   │       └── application-migrate.yml  # one-off Flyway job (no runtime pool)
│   └── test/java/com/evora/backend/
│       ├── controller/ service/      # unit + MVC tests
│       ├── database/                 # migration, role-security, integrity, migrate-profile ITs
│       ├── repository/               # repository ITs (as evora_app_runtime)
│       └── support/                  # Testcontainers PostgreSQL 17 harness + fixtures
├── .env.example
├── compose.yaml
├── mvnw / mvnw.cmd
└── pom.xml
```

## Prerequisites

- **JDK 25** (e.g., Android Studio bundled JBR `25.0.4` or another JDK 25 installation)
- **Docker Desktop** (for running local PostgreSQL 17 via `compose.yaml`)
- `JAVA_HOME` pointing to the JDK 25 directory (no global Maven installation required)

Example for current PowerShell session:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

## Environment Variable Setup

Local credentials are kept out of Git using `backend/.env` (listed in `.gitignore`).

1. Copy `.env.example` to `.env` inside `EVORA/backend`:

   ```powershell
   Copy-Item .env.example .env
   ```

2. Edit `.env` and set a strong local password for `POSTGRES_PASSWORD` and `DB_PASSWORD` (both must match for the local Docker PostgreSQL container).

## PostgreSQL Setup (Docker Compose)

`compose.yaml` defines a PostgreSQL 17 (`postgres:17-alpine`) service (`evora-postgres-dev`) with:
- Database: `evora_dev`
- User: `evora_app`
- Port: `5432`
- Persistent volume: `evora_postgres_data`
- Health check: `pg_isready`

From `EVORA/backend`:

```powershell
# Validate Compose configuration
docker compose config --quiet

# Start PostgreSQL in the background and wait until healthy
docker compose up -d --wait

# Check container status
docker compose ps

# Verify PostgreSQL accepts connections
docker exec evora-postgres-dev pg_isready -U evora_app -d evora_dev
```

### Stopping PostgreSQL

```powershell
# Stop the container while preserving the database volume
docker compose stop

# Or stop and remove containers/network (data volume evora_postgres_data is kept)
docker compose down
```

> **Note:** Avoid running `docker compose down -v` unless you intentionally want to wipe the local database volume.

## Profiles & Startup Commands

### 1. `dev` Profile (PostgreSQL + JPA + Flyway enabled)

Ensure `evora-postgres-dev` is healthy, then start the backend with the `dev` profile from `EVORA/backend`:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Or package and run the JAR:

```powershell
.\mvnw.cmd package -DskipTests
java -jar target\backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev
```

Alternatively, set the environment variable for your session:

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

### 2. `migrate` Profile (One-Off Flyway Job)

Runs Flyway only, as the login given in `MIGRATION_DATABASE_URL` / `MIGRATION_DATABASE_USERNAME` / `MIGRATION_DATABASE_PASSWORD`, and exits. It starts no web server, no JPA and no application connection pool. This is the supported way to migrate Supabase inside an approved migration window, and to migrate a role-separated local database as `evora_migrator`. Procedure: [docs/database/security/README.md](docs/database/security/README.md).

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=migrate"
```

### 3. Default `local` Profile (No Database)

When no profile is specified, `spring.profiles.default: local` excludes DataSource, JPA, and Hibernate auto-configuration so health-only tests and smoke checks run without PostgreSQL:

```powershell
.\mvnw.cmd spring-boot:run
```

## Flyway Database Migrations

- Migration scripts live in `src/main/resources/db/migration/` using Flyway naming (`V<version>__<description>.sql`).
- Current migrations: `V1` (schema `evora`), `V2` (user profiles, battery specs, vehicles), `V3` (charging stations, connectors), `V4` (journeys, routes, charging sessions), `V5` (battery consumption records), plus the `afterMigrate.sql` callback that keeps `evora_app_runtime` away from `flyway_schema_history`.
- `fk_user_profiles_auth_user` (`user_profiles.id -> auth.users.id`) is **not** a Flyway migration. A privileged step attaches it right after `V2` (see [DATABASE_DESIGN.md §5.1](docs/DATABASE_DESIGN.md)). On a local volume without the `auth` stub, the constraint is simply absent.
- In the `dev` profile, Flyway runs automatically on application startup against schema `evora` and tracks applied versions in `evora.flyway_schema_history`. By default it uses the datasource login; set `DB_FLYWAY_USERNAME`/`DB_FLYWAY_PASSWORD` for the role-separated setup.
- Hibernate runs with `ddl-auto: validate`, so schema changes must always be introduced via Flyway migrations.

To inspect applied migrations in PostgreSQL:

```powershell
docker exec evora-postgres-dev psql -U evora_app -d evora_dev -c "SELECT installed_rank, version, description, script, success FROM evora.flyway_schema_history ORDER BY installed_rank;"
```

## Health Endpoints

- **Application Health:** `GET http://localhost:8080/api/v1/health`

  ```json
  {
    "status": "UP",
    "application": "EVORA Backend"
  }
  ```

- **Actuator Health (includes database health in `dev` profile; details remain hidden):** `GET http://localhost:8080/actuator/health`

  ```json
  {
    "groups": ["liveness", "readiness"],
    "status": "UP"
  }
  ```

## REST API (`/api/v1`)

Every endpoint except the health probes needs a Supabase Auth access token: `Authorization: Bearer <access_token>`.
The backend validates it against the project JWKS (`SUPABASE_JWKS_URL`; ES256 or RS256 only), and checks
`iss` (`<SUPABASE_PROJECT_URL>/auth/v1`), `aud = authenticated`, `role = authenticated`, expiry, and a UUID `sub`.
The user id always comes from `sub`; a `userId` in a request body is ignored. When `SUPABASE_JWKS_URL` is
blank, every token is rejected (fail closed).

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/me` | Caller's profile; created on the first call (display name from the token) |
| `PATCH` | `/api/v1/me` | Update display name, distance unit, currency (ISO 4217), timezone (IANA) |
| `GET` | `/api/v1/vehicles` | Caller's vehicles (soft-deleted ones excluded) |
| `POST` | `/api/v1/vehicles` | Create a vehicle; optional client-generated `id`; the first vehicle becomes the default |
| `GET` | `/api/v1/vehicles/{id}` | One vehicle; another user's vehicle is a `404` |
| `PATCH` | `/api/v1/vehicles/{id}` | Partial update; `""` clears optional text fields; `defaultVehicle: true` moves the default |
| `DELETE` | `/api/v1/vehicles/{id}` | Soft delete (tombstone kept for offline sync) |
| `GET` | `/api/v1/battery-specs?category=` | Verified battery-spec catalog (read-only) |
| `GET` | `/api/v1/battery-specs/{id}` | One specification |

- **Errors** are RFC 9457 problem details (`application/problem+json`). Validation errors add an `errors`
  array of `{field, message}`. Database constraint failures return a fixed `409` message with no SQL details.
- **Sync metadata:** every mutation increments `syncVersion`. Clients may send `clientUpdatedAt`.
- **OpenAPI contract:** `GET /v3/api-docs` (served by the `dev` profile only).
- **CORS:** off unless `EVORA_CORS_ALLOWED_ORIGINS` lists exact origins. Native mobile apps do not need it.
- **Battery-spec catalog:** the table has no owner column, so the API cannot create specs. The catalog is
  seeded by operators, and it is empty until curated data is added in a new migration.

## Testing Commands

Run compile, all tests, and package build using Maven Wrapper:

```powershell
.\mvnw.cmd compile
.\mvnw.cmd test
.\mvnw.cmd package
```

`.\mvnw.cmd test` runs 82 tests. Besides the unit, MVC and context tests, the integration tests start **disposable** `postgres:17-alpine` containers through Testcontainers, so **Docker Desktop must be running**. Each container is initialised with the repository's `docs/database/security/local/init` scripts. Flyway runs as `evora_migrator`, `p001-local` attaches the auth FK, and the application runs as `evora_app_runtime`. They verify:

- `MigrationAndRoleSecurityIntegrationTest`: `V1`–`V5` order and owner, the runtime privilege matrix (DML only, no DDL/TRUNCATE, no `auth`, no Flyway history), role attributes, function `EXECUTE` revocation, and RLS state.
- `ReferentialIntegrityIntegrationTest`: cross-tenant composite FKs, column-list `SET NULL`, the deferred invariants, `auth.users` cascade, `CHECK` and partial unique constraints.
- `RepositoryIntegrationTest`: every repository through JPA (after Hibernate `validate`), owner scoping, `jsonb` and enum round trips.
- `MigrateProfileIntegrationTest`: the `migrate` profile migrates without any application `DataSource` and is repeatable.
- `ApiSecurityIntegrationTest`, `CorsConfiguredIntegrationTest`: public vs protected endpoints, 11 kinds of rejected token (expired, wrong issuer/audience/role, foreign key, `alg: none`, ...), security headers, no session cookie, CORS, problem-details errors, and the OpenAPI document.
- `ProfileApiIntegrationTest`, `VehicleApiIntegrationTest`: lazy profile provisioning, cross-user isolation (`404`), owner taken only from the token, default-vehicle switching, validation, `409` conflicts, soft delete, and the read-only spec catalog. Tokens are signed with an in-memory ES256 key and verified by the production decoder.

These tests never touch `evora-postgres-dev` or the `evora_postgres_data` volume.

## Troubleshooting

- **`Connection refused` to `localhost:5432`:** Confirm Docker Desktop is running and start PostgreSQL with `docker compose up -d --wait`. Check `docker compose ps` to ensure `evora-postgres-dev` shows `(healthy)`.
- **Password authentication failed for `evora_app`:** Ensure `POSTGRES_PASSWORD` and `DB_PASSWORD` in `.env` match. Note that PostgreSQL only initializes `POSTGRES_USER` and `POSTGRES_PASSWORD` when the `evora_postgres_data` volume is first created; if you changed `POSTGRES_PASSWORD` afterward, either update the password inside Postgres or recreate the local volume (`docker compose down -v; docker compose up -d --wait`).
- **`Could not resolve placeholder 'DB_PASSWORD'`:** Ensure `backend/.env` exists (copied from `.env.example`) or export `DB_PASSWORD` in your shell before running with the `dev` profile, and run commands from `EVORA/backend`.
- **Port `5432` already in use:** Another local PostgreSQL instance is bound to `5432`. Stop the conflicting service or set `POSTGRES_PORT` and `DB_PORT` to a free port in `.env`.
- **Integration tests fail with `Could not find a valid Docker environment`:** Start Docker Desktop. Testcontainers needs a running Docker engine; the unit tests alone do not.
- **`permission denied for database ...` while migrating as `evora_migrator`:** `V1` runs `CREATE SCHEMA IF NOT EXISTS`, which checks database `CREATE` even when the schema exists. Locally `02-local-roles.sql` grants it. In Supabase it is granted only for the first migration window (security runbook §3).
- **Flyway checksum mismatch:** Never edit an already-applied `V*__*.sql` migration file; add a new incremented migration (e.g., `V2__...sql`) instead.
