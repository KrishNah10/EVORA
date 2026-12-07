# EVORA Backend

Backend service for **EVORA — Offline-First Agentic EV Journey Planner**, providing REST APIs for EV journey planning, battery-aware routing, charging station discovery, vehicle telemetry integration, and offline-first synchronization.

## Technology Stack

- **Language:** Java 25 (JDK 25.0.4)
- **Framework:** Spring Boot 4.2.0
- **Build Tool:** Maven Wrapper (`mvnw.cmd` / `mvnw`, Apache Maven 3.10.2)
- **Database:** PostgreSQL 17 (`postgres:17-alpine` via Docker Compose)
- **Database Migrations:** Flyway (`spring-boot-starter-flyway`, `flyway-database-postgresql`)
- **Sign-in:** Keycloak 26.8 (OpenID Connect) via Docker Compose; the API is an OAuth2 resource server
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
│   ├── PHASE_2_COMPLETION_REPORT.md  # historical (Supabase-era) Phase 2 report
│   └── archive/supabase/             # cleanup script for the former Supabase project
├── keycloak/
│   └── evora-realm.json              # realm "evora" + client "evora-mobile", imported on first start
├── src/
│   ├── main/
│   │   ├── java/com/evora/backend/
│   │   │   ├── config/               # security, CORS, OpenAPI, @DatabaseBacked
│   │   │   ├── controller/           # health, profile, vehicle, battery-spec endpoints
│   │   │   ├── dto/                  # request/response records
│   │   │   ├── entity/               # 9 JPA entities, BaseEntity, SyncableEntity
│   │   │   │   └── enums/            # 18 enums persisted as CHECK-constrained VARCHAR
│   │   │   ├── repository/           # 9 Spring Data repositories (user-owned = owner-scoped only)
│   │   │   ├── security/             # OIDC JWT decoder, AuthenticatedUser
│   │   │   ├── service/              # business logic
│   │   │   └── EvoraBackendApplication.java
│   │   └── resources/
│   │       ├── db/migration/         # V1..V5
│   │       ├── application.yml       # common + default "local" profile (no database)
│   │       └── application-dev.yml   # local Docker PostgreSQL 17 + local Keycloak
│   └── test/java/com/evora/backend/
│       ├── api/                      # HTTP-level API and security ITs
│       ├── controller/ service/      # unit + MVC tests
│       ├── database/                 # migration and referential-integrity ITs
│       ├── repository/               # repository ITs
│       ├── security/                 # decoder and principal unit tests
│       └── support/                  # Testcontainers PostgreSQL 17 harness, test tokens, fixtures
├── .env.example
├── compose.yaml
├── mvnw / mvnw.cmd
└── pom.xml
```

## Prerequisites

- **JDK 25** (e.g., Android Studio bundled JBR `25.0.4` or another JDK 25 installation)
- **Docker Desktop** (for running local PostgreSQL 17 and Keycloak via `compose.yaml`)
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
3. Optional: set `KEYCLOAK_ADMIN_PASSWORD` to get a Keycloak admin console login. It is only read when the Keycloak volume is first created.

## PostgreSQL and Keycloak (Docker Compose)

`compose.yaml` defines two services.

PostgreSQL 17 (`postgres:17-alpine`, container `evora-postgres-dev`):
- Database: `evora_dev`
- User: `evora_app`, the only login. It owns schema `evora`, runs Flyway, and serves the application.
- Port: `5432`
- Persistent volume: `evora_postgres_data`
- Health check: `pg_isready`

Keycloak 26.8.2 (container `evora-keycloak-dev`, development mode):
- URL: `http://localhost:8081` (`KEYCLOAK_URL` / `KEYCLOAK_PORT`); admin console at `/admin` when `KEYCLOAK_ADMIN_PASSWORD` was set
- Realm `evora`, imported from `keycloak/evora-realm.json` on the first start only (later edits need a re-import or the admin console)
- Persistent volume: `evora_keycloak_data` (users and sessions)
- Health check: readiness endpoint on the management port

From `EVORA/backend`:

```powershell
# Validate Compose configuration
docker compose config --quiet

# Start PostgreSQL and Keycloak in the background and wait until both are healthy
docker compose up -d --wait

# Check container status
docker compose ps

# Verify PostgreSQL accepts connections
docker exec evora-postgres-dev pg_isready -U evora_app -d evora_dev
```

### Stopping the services

```powershell
# Stop the containers while preserving the volumes
docker compose stop

# Or stop and remove containers/network (volumes evora_postgres_data and evora_keycloak_data are kept)
docker compose down
```

> **Note:** Avoid running `docker compose down -v` unless you intentionally want to wipe the local database and all local Keycloak users.

## Sign-in (Keycloak)

The realm `evora` allows self-registration with e-mail as the username, enforces a 12-character minimum password, and locks out brute-force attempts. E-mail verification and password reset are off because the local setup has no mail server.

The mobile app uses the public client `evora-mobile`: authorization code flow with PKCE (`S256`) only, with redirect URIs `evora://*` and `exp://*`. Its access tokens carry the `evora-api` audience the backend requires, and ID tokens do not.

- **Issuer:** `<KEYCLOAK_URL>/realms/evora`. `KEYCLOAK_URL` fixes it, so it is the same however Keycloak is reached. To test on a phone, set `KEYCLOAK_URL` to this computer's LAN address and point `EVORA_JWT_ISSUER` / `EVORA_JWT_JWKS_URI` at the same host.
- **Accounts and passwords:** registration, login and password storage happen entirely in Keycloak (which hashes
  passwords). The EVORA database stores no credentials, and the API has no login or register endpoint.
- **Sign-out:** the app ends the Keycloak session at `<issuer>/protocol/openid-connect/logout` with its refresh
  token, which then stops working. The API is stateless, so an access token issued before sign-out stays valid until
  it expires (5 minutes, `accessTokenLifespan` in the realm).
- **Manual API calls (curl):** `evora-mobile` deliberately has no password grant. For local experiments, create a separate client in the admin console with *Direct access grants* and an `evora-api` audience mapper. Never enable the password grant on `evora-mobile`.

## Profiles & Startup Commands

### 1. `dev` Profile (PostgreSQL + JPA + Flyway enabled)

Ensure `evora-postgres-dev` and `evora-keycloak-dev` are healthy, then start the backend with the `dev` profile from `EVORA/backend`:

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
- Current migrations: `V1` (schema `evora`), `V2` (user profiles, battery specs, vehicles), `V3` (charging stations, connectors), `V4` (journeys, routes, charging sessions), `V5` (battery consumption records).
- `user_profiles` is the root of all user-owned data. Its `id` is the Keycloak user id (token `sub`); identities live in Keycloak, so there is no foreign key to an auth table.
- In the `dev` profile, Flyway runs automatically on application startup as `evora_app` against schema `evora` and tracks applied versions in `evora.flyway_schema_history`.
- Hibernate runs with `ddl-auto: validate`, so schema changes must always be introduced via Flyway migrations.
- A database created before `V2`–`V5` existed (for example an older `evora-postgres-dev` volume) gets them on the
  next `dev` start. They only create objects; nothing existing is dropped. Never edit an applied migration: add `V6`.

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

Every endpoint except the health probes needs a Keycloak access token: `Authorization: Bearer <access_token>`.
The backend verifies the signature against the realm's JWKS (`EVORA_JWT_JWKS_URI`; RS256 or ES256 only) and checks
`iss` (`EVORA_JWT_ISSUER`), that `aud` contains `evora-api` (`EVORA_JWT_AUDIENCE`), expiry, and a UUID `sub`.
The `dev` profile defaults both URLs to the local Keycloak. The user id always comes from `sub`; a `userId` in
a request body is ignored. When `EVORA_JWT_JWKS_URI` is blank, every token is rejected (fail closed).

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
| `GET` | `/api/v1/stations?minLat=&maxLat=&minLon=&maxLon=` | Stations in a bounding box (at most 2° per side), sorted by name. Optional `connectorType`, `minPowerKw` (a station matches when any one connector meets both) and `limit` (default 100, max 200). The response has `truncated: true` when more stations matched |
| `GET` | `/api/v1/stations/{id}` | One station with its connectors |
| `GET` | `/api/v1/journeys` | Caller's journeys, most recently updated first (soft-deleted ones excluded) |
| `POST` | `/api/v1/journeys` | Plan a journey for one of the caller's vehicles; target arrival SoC defaults to the vehicle's reserve |
| `GET` | `/api/v1/journeys/{id}` | One journey |
| `PATCH` | `/api/v1/journeys/{id}` | Edit the plan (only while `PLANNED`), change `journeyStatus`, or record offline start/completion times |
| `DELETE` | `/api/v1/journeys/{id}` | Soft delete; its routes are no longer reachable |
| `GET` | `/api/v1/journeys/{id}/routes` | Route snapshots, by version |
| `POST` | `/api/v1/journeys/{id}/routes` | Add a route snapshot (next version); the first route, or one sent with `selected: true`, becomes the selected route |
| `GET` | `/api/v1/journeys/{id}/routes/{routeId}` | One route snapshot |
| `POST` | `/api/v1/journeys/{id}/routes/{routeId}/select` | Make this the journey's selected route |
| `GET` | `/api/v1/charging-sessions` | Caller's charging sessions, most recent first (not-yet-started ones lead). With `?journeyId=`, that journey's stops in time order |
| `POST` | `/api/v1/charging-sessions` | Record a session for one of the caller's vehicles: planned, live, or logged afterwards. Optional journey, catalog station/connector or ad-hoc location |
| `GET` | `/api/v1/charging-sessions/{id}` | One session |
| `PATCH` | `/api/v1/charging-sessions/{id}` | Correct measurements or links, change `sessionStatus`, or record offline start/end times |
| `DELETE` | `/api/v1/charging-sessions/{id}` | Soft delete |
| `POST` | `/api/v1/battery-records` | Upload 1–500 battery readings in one atomic batch; re-sent ids return the stored reading (`created` counts the new ones) |
| `GET` | `/api/v1/battery-records?vehicleId=` | A vehicle's readings in `[from, to)` (default: the last 7 days), oldest first; `limit` default 500, max 2000, `truncated` flag |
| `GET` | `/api/v1/battery-records?journeyId=` | Readings taken on one journey, oldest first (same `limit`) |
| `GET` | `/api/v1/battery-records/latest?vehicleId=` | The vehicle's most recent reading (last known state of charge) |
| `GET` | `/api/v1/battery-records/{id}` | One reading |

- **Errors** are RFC 9457 problem details (`application/problem+json`). Validation errors add an `errors`
  array of `{field, message}`. Database constraint failures return a fixed `409` message with no SQL details.
- **Sync metadata:** every mutation increments `syncVersion`. Clients may send `clientUpdatedAt`.
- **OpenAPI contract:** `GET /v3/api-docs` (served by the `dev` profile only).
- **CORS:** off unless `EVORA_CORS_ALLOWED_ORIGINS` lists exact origins. Native mobile apps do not need it.
- **Journey status:** `PLANNED → ACTIVE | CANCELLED`; `ACTIVE`, `PAUSED` and `RECOVERED_OFFLINE` move between
  each other and to `COMPLETED` or `CANCELLED`, which are final. Any other change is a `400`. Entering `ACTIVE`
  or `COMPLETED` stamps the start or completion time unless the client already sent one (offline trips);
  client times may not be more than 5 minutes in the future. Routes cannot be added to a finished journey.
- **Charging-session status:** `PLANNED → IN_PROGRESS | ABORTED | FAILED`; `IN_PROGRESS → COMPLETED | ABORTED |
  FAILED`, which are final. Entering `IN_PROGRESS` stamps `startedAt`, and leaving it stamps `endedAt`, unless
  the client sent them. Measurements, cost and links stay correctable after the session ends (receipts arrive
  late). A connector must belong to the session's station; a new `stationId` alone drops the old connector.
- **Battery readings are append-only:** there is no update or delete endpoint (the table has no tombstone
  column). Each upload is all-or-nothing, so a retry after a dropped connection is safe.
- **Ownership in request bodies:** a `vehicleId`, `journeyId` or `journeyRouteId` that is not the caller's
  own (live) record is a `400` (it does not reveal whether the record exists). Query filters such as
  `?vehicleId=` or `?journeyId=` that point at someone else's record just return nothing.
- **Station catalog:** shared and read-only through the API; it has no data until a station feed is imported.
- **Battery-spec catalog:** the table has no owner column, so the API cannot create specs. The catalog is
  seeded by operators, and it is empty until curated data is added in a new migration. Every vehicle needs a
  `batterySpecId`, so until then vehicles (and the journeys, sessions and readings that need one) can only be
  created in tests. Only specs marked verified are listed; any existing spec id is accepted.
- **Status codes:** `200`/`201` (with `Location`)/`204` on success; `400` for validation, malformed JSON, wrong
  types and refused state changes; `401` for a missing or invalid token; `404` for a missing resource *and* for
  another user's (so nothing is revealed); `405`/`415` for a wrong method or content type; `409` for a database
  conflict (reused id, duplicate VIN). `403` is not used: there are no roles yet, and ownership failures are
  `404`/`400` by design. `422` is not used. Unexpected failures are a `500` with a fixed message.

## Testing Commands

Run compile, all tests, and package build using Maven Wrapper:

```powershell
.\mvnw.cmd compile
.\mvnw.cmd test
.\mvnw.cmd package
```

`.\mvnw.cmd test` runs 126 tests. Besides the unit, MVC and context tests, the integration tests start a **disposable** `postgres:17-alpine` container through Testcontainers, so **Docker Desktop must be running**. It is set up like `compose.yaml`: `evora_app` runs Flyway and the application. They verify:

- `MigrationIntegrationTest`: `V1`–`V5` order, the exact table set, `user_profiles` as the root table, no `PUBLIC` access to `evora`, RLS state, and the invariant trigger functions.
- `ReferentialIntegrityIntegrationTest`: cross-tenant composite FKs, column-list `SET NULL`, the deferred invariants, the `user_profiles` cascade, `CHECK` and partial unique constraints.
- `RepositoryIntegrationTest`: every repository through JPA (after Hibernate `validate`), owner scoping, `jsonb` and enum round trips.
- `ApiSecurityIntegrationTest`, `CorsConfiguredIntegrationTest`: public vs protected endpoints, 11 kinds of rejected token (expired, wrong issuer or realm, missing or wrong audience, ID token, foreign key, `alg: none`, ...), security headers, no session cookie, CORS, problem-details errors, and the OpenAPI document.
- `OidcJwtDecodersTest`: fail-closed and startup checks, and display names from the standard OIDC claims.
- `StationApiIntegrationTest`: bounding-box search, connector and power filters, stable ordering, truncation, and the box and limit checks.
- `JourneyApiIntegrationTest`: journey defaults and rounding, vehicle ownership in the body, cross-user `404`s, the status lifecycle and offline times, soft-delete tombstones, and versioned routes with a single selected route.
- `ChargingSessionApiIntegrationTest`: vehicle and journey ownership, station/connector consistency, the status lifecycle with stamped and offline times, late corrections, list ordering and the journey filter, `409` on a reused id, and soft-delete tombstones.
- `BatteryRecordApiIntegrationTest`: batch order and rounding, safe retries, all-or-nothing batches, ownership of every link (vehicle, journey, route), validation paths such as `records[1].vehicleId`, time windows, `truncated`, the latest reading, and append-only reads.
- `ApiErrorHandlingIntegrationTest`: malformed JSON, wrong types, `405`/`415`, and an unexpected failure as a generic `500`, none of them leaking parser, exception or internal details.
- `ProfileApiIntegrationTest`, `VehicleApiIntegrationTest`: lazy profile provisioning, cross-user isolation (`404`), owner taken only from the token, default-vehicle switching, validation, `409` conflicts, soft delete, and the read-only spec catalog. Tokens are signed with an in-memory ES256 key and verified by the production decoder.

These tests never touch `evora-postgres-dev`, Keycloak, or the local volumes.

## Troubleshooting

- **`Connection refused` to `localhost:5432`:** Confirm Docker Desktop is running and start PostgreSQL with `docker compose up -d --wait`. Check `docker compose ps` to ensure `evora-postgres-dev` shows `(healthy)`.
- **Password authentication failed for `evora_app`:** Ensure `POSTGRES_PASSWORD` and `DB_PASSWORD` in `.env` match. Note that PostgreSQL only initializes `POSTGRES_USER` and `POSTGRES_PASSWORD` when the `evora_postgres_data` volume is first created; if you changed `POSTGRES_PASSWORD` afterward, either update the password inside Postgres or recreate the local volume (`docker compose down -v; docker compose up -d --wait`).
- **`Could not resolve placeholder 'DB_PASSWORD'`:** Ensure `backend/.env` exists (copied from `.env.example`) or export `DB_PASSWORD` in your shell before running with the `dev` profile, and run commands from `EVORA/backend`.
- **Port `5432` already in use:** Another local PostgreSQL instance is bound to `5432`. Stop the conflicting service or set `POSTGRES_PORT` and `DB_PORT` to a free port in `.env`.
- **Integration tests fail with `Could not find a valid Docker environment`:** Start Docker Desktop. Testcontainers needs a running Docker engine; the unit tests alone do not.
- **Every API call returns `401` in `dev`:** Check that Keycloak is healthy (`docker compose ps`) and that the token's `iss` (always `<KEYCLOAK_URL>/realms/evora`) equals `EVORA_JWT_ISSUER` exactly, including host and port. After changing `KEYCLOAK_URL`, update `EVORA_JWT_ISSUER` and `EVORA_JWT_JWKS_URI` too.
- **Keycloak keeps restarting with `bootstrap-admin-username available only when bootstrap admin password is set`:** Use the compose file from this repository; its entrypoint unsets the admin variables when `KEYCLOAK_ADMIN_PASSWORD` is empty.
- **Realm changes in `keycloak/evora-realm.json` have no effect:** The realm is imported only when it does not exist yet. Recreate the Keycloak volume (`docker compose down`, `docker volume rm evora_keycloak_data`, `docker compose up -d --wait`); this deletes local Keycloak users.
- **Flyway checksum mismatch:** Never edit an already-applied `V*__*.sql` migration file; add a new incremented migration (e.g., `V2__...sql`) instead.
