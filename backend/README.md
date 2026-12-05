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
├── .mvn/wrapper/
│   └── maven-wrapper.properties
├── src/
│   ├── main/
│   │   ├── java/com/evora/backend/
│   │   │   ├── controller/
│   │   │   │   └── HealthController.java
│   │   │   ├── dto/
│   │   │   │   └── HealthResponse.java
│   │   │   ├── service/
│   │   │   │   └── HealthService.java
│   │   │   └── EvoraBackendApplication.java
│   │   └── resources/
│   │       ├── db/migration/
│   │       │   └── V1__create_initial_schema.sql
│   │       ├── application.properties
│   │       ├── application.yml
│   │       └── application-dev.yml
│   └── test/
│       └── java/com/evora/backend/
│           ├── controller/
│           │   └── HealthControllerTest.java
│           ├── service/
│           │   └── HealthServiceTest.java
│           └── EvoraBackendApplicationTests.java
├── .env.example
├── .gitignore
├── compose.yaml
├── mvnw
├── mvnw.cmd
├── pom.xml
└── README.md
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

### 2. Default `local` Profile (No Database)

When no profile is specified, `spring.profiles.default: local` excludes DataSource, JPA, and Hibernate auto-configuration so health-only tests and smoke checks run without PostgreSQL:

```powershell
.\mvnw.cmd spring-boot:run
```

## Flyway Database Migrations

- Migration scripts live in `src/main/resources/db/migration/` using Flyway naming (`V<version>__<description>.sql`).
- In the `dev` profile, Flyway runs automatically on application startup against schema `evora` and tracks applied versions in `evora.flyway_schema_history`.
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

## Testing Commands

Run compile, unit/MVC/context tests, and package build using Maven Wrapper:

```powershell
.\mvnw.cmd compile
.\mvnw.cmd test
.\mvnw.cmd package
```

## Troubleshooting

- **`Connection refused` to `localhost:5432`:** Confirm Docker Desktop is running and start PostgreSQL with `docker compose up -d --wait`. Check `docker compose ps` to ensure `evora-postgres-dev` shows `(healthy)`.
- **Password authentication failed for `evora_app`:** Ensure `POSTGRES_PASSWORD` and `DB_PASSWORD` in `.env` match. Note that PostgreSQL only initializes `POSTGRES_USER` and `POSTGRES_PASSWORD` when the `evora_postgres_data` volume is first created; if you changed `POSTGRES_PASSWORD` afterward, either update the password inside Postgres or recreate the local volume (`docker compose down -v; docker compose up -d --wait`).
- **`Could not resolve placeholder 'DB_PASSWORD'`:** Ensure `backend/.env` exists (copied from `.env.example`) or export `DB_PASSWORD` in your shell before running with the `dev` profile, and run commands from `EVORA/backend`.
- **Port `5432` already in use:** Another local PostgreSQL instance is bound to `5432`. Stop the conflicting service or set `POSTGRES_PORT` and `DB_PORT` to a free port in `.env`.
- **Flyway checksum mismatch:** Never edit an already-applied `V*__*.sql` migration file; add a new incremented migration (e.g., `V2__...sql`) instead.
