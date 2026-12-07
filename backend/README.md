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
│   ├── DATABASE_DESIGN.md            # entity model, constraints, implementation notes
│   ├── PHASE_2_COMPLETION_REPORT.md  # historical (Supabase-era) Phase 2 report
│   └── archive/supabase/             # archived cleanup script for the former Supabase project (never run it)
├── e2e/                              # live end-to-end harness (real Keycloak + API jar + throwaway PostgreSQL)
├── keycloak/
│   └── evora-realm.json              # realm "evora" + client "evora-mobile", imported on first start
├── src/
│   ├── main/
│   │   ├── java/com/evora/backend/
│   │   │   ├── config/               # security, CORS, OpenAPI, request-size cap, @DatabaseBacked
│   │   │   ├── controller/           # health, profile, vehicle, catalogue, station, journey, session, reading endpoints
│   │   │   ├── dto/                  # request/response records
│   │   │   ├── entity/               # 11 JPA entities, BaseEntity, SyncableEntity
│   │   │   │   └── enums/            # 19 enums persisted as CHECK-constrained VARCHAR
│   │   │   ├── repository/           # 11 Spring Data repositories (user-owned = owner-scoped only)
│   │   │   ├── security/             # OIDC JWT decoder, AuthenticatedUser, DeletedAccountGuard
│   │   │   ├── service/              # business logic
│   │   │   └── EvoraBackendApplication.java
│   │   └── resources/
│   │       ├── db/migration/         # V1..V7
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
- **Account deletion:** the realm enables Keycloak's `delete_account` required action and gives every user the
  `account/delete-account` role. The app first calls `DELETE /api/v1/me?confirm=true`, then opens the normal
  authorization request with `kc_action=delete_account` (re-authentication, then Keycloak's confirmation page).
  No admin credential is involved. Details: [`docs/ACCOUNT_DELETION.md`](../docs/ACCOUNT_DELETION.md).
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
- Current migrations: `V1` (schema `evora`), `V2` (user profiles, battery specs, vehicles), `V3` (charging stations, connectors), `V4` (journeys, routes, charging sessions), `V5` (battery consumption records), `V6` (battery-spec provenance columns and `vehicle_battery_spec_sources`, the `deleted_accounts` tombstone table, VIN unique per owner instead of globally), `V7` (data only: the verified Tata Motors / Mahindra catalogue, 30 specs with 68 sources; see `docs/catalog/` in the repository root), `V8` (per-user locked `user_sync_state`, durable append-only `sync_change_log`, `change_seq` triggers across all 6 user-owned tables, and `create_payload_hash` columns).
- `user_profiles` is the root of all user-owned data. Its `id` is the Keycloak user id (token `sub`); identities live in Keycloak, so there is no foreign key to an auth table.
- In the `dev` profile, Flyway runs automatically on application startup as `evora_app` against schema `evora` and tracks applied versions in `evora.flyway_schema_history`.
- Hibernate runs with `ddl-auto: validate`, so schema changes must always be introduced via Flyway migrations.
- A database created before `V2`–`V7` existed (for example an older `evora-postgres-dev` volume) gets them on the
  next `dev` start. `V6` relaxes three `NOT NULL` columns, adds columns and tables, and swaps two unique indexes
  (the old global VIN index for a per-owner one, the old catalogue key for one that includes generation and drive
  layout). No table or row is dropped, which `CatalogAndUpgradeMigrationIntegrationTest` checks by upgrading a
  populated `V5` database. **Back up first** (see the repository's `docs/PHASE_3_HANDOVER.md`). Never edit an
  applied migration: add `V8`.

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
| `PATCH` | `/api/v1/me` | Update display name, distance unit, currency (ISO 4217), timezone (IANA); requires `expectedSyncVersion` |
| `DELETE` | `/api/v1/me?confirm=true` | Immediately and permanently erase the caller's EVORA data (profile and everything it owns), record a tombstone, and return `{evoraDataDeleted, deletedAt, identityAccountDeleted: false, identityAccountAction: "delete_account"}`. The client then runs Keycloak's `delete_account` action. Without `confirm=true` it is a `400`. See [`docs/ACCOUNT_DELETION.md`](../docs/ACCOUNT_DELETION.md) |
| `GET` | `/api/v1/vehicles` | Caller's vehicles (soft-deleted ones excluded) |
| `POST` | `/api/v1/vehicles` | Create a vehicle; optional client-generated `id` (normalized payload hash supports `200 Idempotent-Replay: true`, `409` mismatch/foreign-id, `410` deleted-id); the first vehicle becomes the default |
| `GET` | `/api/v1/vehicles/{id}` | One vehicle; another user's vehicle is a `404` |
| `PATCH` | `/api/v1/vehicles/{id}` | Partial update requiring `expectedSyncVersion` (`409` with server record on stale version); `""` clears optional text fields; `defaultVehicle: true` moves the default |
| `DELETE` | `/api/v1/vehicles/{id}?expectedSyncVersion=` | Soft delete (tombstone kept for offline sync); requires `expectedSyncVersion` |
| `GET` | `/api/v1/battery-specs?category=&make=&model=` | Public anonymous verified battery-spec catalogue (ignores `Authorization` header; `Cache-Control: public, max-age=300`). All filters optional; `make` and `model` match exactly, ignoring case (max 100 characters). Each entry carries its `sources` |
| `GET` | `/api/v1/battery-specs/{id}` | Public anonymous specification detail (`Cache-Control: public, max-age=300`) |
| `GET` | `/api/v1/stations?minLat=&maxLat=&minLon=&maxLon=` | Public anonymous stations in a bounding box (`<= 2°` per side, ignores `Authorization` header; independent `Cache-Control: public, max-age=60`). Optional `connectorType`, `minPowerKw`, `limit` (`<= 200`), `truncated` flag |
| `GET` | `/api/v1/stations/{id}` | Public anonymous station detail with connectors (`Cache-Control: public, max-age=60`) |
| `GET` | `/api/v1/journeys` | Caller's journeys, most recently updated first (soft-deleted ones excluded) |
| `POST` | `/api/v1/journeys` | Plan a journey for one of the caller's vehicles (idempotent client `id`, target arrival SoC defaults to vehicle reserve and warns via `targetBelowReserveWarning` without mutating when lower) |
| `GET` | `/api/v1/journeys/{id}` | One journey |
| `PATCH` | `/api/v1/journeys/{id}` | Edit the plan (only while `PLANNED`), change `journeyStatus`, or record offline start/completion times; requires `expectedSyncVersion` |
| `DELETE` | `/api/v1/journeys/{id}?expectedSyncVersion=` | Soft delete requiring `expectedSyncVersion`; its routes are no longer reachable |
| `GET` | `/api/v1/journeys/{id}/routes` | Route snapshots, by version |
| `POST` | `/api/v1/journeys/{id}/routes` | Add a route snapshot (idempotent client `id`, validates `waypointsSummary` against Waypoint Schema `v1`: 2–100 items, `ORIGIN` first, `DESTINATION` last, <= 64 KiB) |
| `GET` | `/api/v1/journeys/{id}/routes/{routeId}` | One route snapshot |
| `POST` | `/api/v1/journeys/{id}/routes/{routeId}/select` | Make this the journey's selected route |
| `GET` | `/api/v1/charging-sessions` | Caller's charging sessions, most recent first (not-yet-started ones lead). With `?journeyId=`, that journey's stops in time order |
| `POST` | `/api/v1/charging-sessions` | Record a session (idempotent client `id`, planned/live/logged afterwards; optional journey, station/connector or ad-hoc location) |
| `GET` | `/api/v1/charging-sessions/{id}` | One session |
| `PATCH` | `/api/v1/charging-sessions/{id}` | Correct measurements or links, change `sessionStatus`, or record offline times; requires `expectedSyncVersion` |
| `DELETE` | `/api/v1/charging-sessions/{id}?expectedSyncVersion=` | Soft delete requiring `expectedSyncVersion` |
| `POST` | `/api/v1/battery-records` | Upload 1–500 battery readings in one atomic batch; re-sent ids return the stored reading (`created` counts the new ones) |
| `GET` | `/api/v1/battery-records?vehicleId=` | A vehicle's readings in `[from, to)` (default: the last 7 days), oldest first; `limit` default 500, max 2000, `truncated` flag |
| `GET` | `/api/v1/battery-records?journeyId=` | Readings taken on one journey, oldest first (same `limit`) |
| `GET` | `/api/v1/battery-records/latest?vehicleId=` | The vehicle's most recent reading (last known state of charge) |
| `GET` | `/api/v1/battery-records/{id}` | One reading |
| `GET` | `/api/v1/sync/changes?cursor=&limit=` | Incremental pull sync feed ordered by per-user monotonic `changeSeq` (`limit` 1–500); retains durable delete tombstones and signals `fullResyncRequired` when cursor is out of window |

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
- **Battery-spec catalogue:** the table has no owner column, so the API cannot create specs. `V7` seeds 30
  verified Tata Motors and Mahindra specifications (one row per model, generation, drive layout and battery
  capacity), each with its public sources (URL, publisher, dates, fields covered, evidence note). Values the
  sources did not establish are `null`, never guessed: `usableCapacityKwh` and `baselineEfficiencyWhPerKm` are
  `null` for every V7 row, and `ratedRangeKm` is `null` where sources conflict. A non-null `ratedRangeKm` always
  comes with its `rangeTestCycle` as published (for example `MIDC P1+P2`). Five rows still on hold, and the excluded models,
  are listed in `docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md`. Only verified specs are listed; any existing
  spec id is accepted for a vehicle.
- **VIN:** unique per owner among live vehicles (index `uq_vehicles_user_vin`). Another account's VIN is neither
  revealed nor blocking; reusing your own VIN is a `409` with the fixed conflict message.
- **Request size:** bodies over 1 MiB (`evora.http.max-request-body-bytes`, default `1048576`) are rejected with
  `413 Payload too large`, both when `Content-Length` declares it and when a chunked body exceeds it.
- **Deleted accounts:** after `DELETE /api/v1/me`, every `/api/v1/**` request with that subject's token is a
  `403` problem titled `Account deleted` (the access token may still be valid for up to 5 minutes).
- **Status codes:** `200` (with optional `Idempotent-Replay: true`) / `201` (with `Location`) / `204` on success; `400` for validation, malformed JSON, wrong types, missing `expectedSyncVersion`, invalid waypoint schema v1, and refused state changes; `401` for a missing or invalid token on protected endpoints; `403` only for a deleted account; `404` for a missing resource *and* for another user's (so nothing is revealed); `405`/`415` for a wrong method or content type; `409` for idempotency payload/owner conflicts, duplicate VIN of your own, and optimistic `expectedSyncVersion` conflicts (including `currentSyncVersion` and current `record` for the owner only); `410` when retrying a deleted client ID; `413` for an oversized body; `429` with `Retry-After` when exceeding the public catalogue rate limit. `422` is not used. Unexpected failures are a `500` with a fixed message.
- **Public catalogue rate limiting:** `PublicCatalogRateLimitFilter` enforces a per-client-IP token bucket (`60 req/min`, burst `20`) strictly on `GET /api/v1/battery-specs*` and `GET /api/v1/stations*` (using `remoteAddr`, returning `429` ProblemDetail + `Retry-After`). State is in-process per JVM instance; multi-instance production deployments require gateway/Redis distributed rate limiting in Phase 6.

## Testing Commands

Run compile, all tests, and package build using Maven Wrapper:

```powershell
.\mvnw.cmd compile
.\mvnw.cmd test
.\mvnw.cmd package
```

`.\mvnw.cmd -B clean verify` runs 170 tests (0 failures, 0 skipped on 2026-12-08). Besides the unit, MVC and context tests, the integration tests start a **disposable** `postgres:17-alpine` container through Testcontainers, so **Docker Desktop must be running**. It is set up like `compose.yaml`: `evora_app` runs Flyway and the application. They verify:

- `MigrationIntegrationTest`: `V1`–`V8` order, exact table set (`user_sync_state`, `sync_change_log`), `user_profiles` as the root table, no `PUBLIC` access to `evora`, RLS state, and the invariant/sync trigger functions.
- `SyncSequenceConcurrencyIntegrationTest`: PG 17 proof that per-user `user_sync_state` row locks serialize concurrent writers until commit, rollback leaves zero gaps, independent users do not block each other, and all 6 user tables + tombstones log cleanly.
- `SyncChangesApiIntegrationTest`: `GET /api/v1/sync/changes` cursor pagination (`limit <= 500`), ordered replay across all 6 entity types, durable delete tombstones, tenant isolation, and `fullResyncRequired` on invalid/compacted cursors.
- `PublicCatalogRateLimitFilterTest`, `PublicCatalogRateLimitIntegrationTest`: token-bucket `20` burst / `60 rpm` enforcement, `429` ProblemDetail + `Retry-After`, IP isolation, header-spoof resistance, and independent `Cache-Control` headers (`300` s battery specs vs `60` s stations).
- `WaypointValidatorTest`: Waypoint Schema `v1` rules, endpoint placement, sequence ordering, `> 100` limit, unsupported versions, and 64 KiB UTF-8 byte cap.
- `ReferentialIntegrityIntegrationTest`: cross-tenant composite FKs, column-list `SET NULL`, the deferred invariants, the `user_profiles` cascade, `CHECK` and partial unique constraints.
- `RepositoryIntegrationTest`: every repository through JPA (after Hibernate `validate`), owner scoping, `jsonb` and enum round trips.
- `ApiSecurityIntegrationTest`, `CorsConfiguredIntegrationTest`: public vs protected endpoints, 11 kinds of rejected token (expired, wrong issuer or realm, missing or wrong audience, ID token, foreign key, `alg: none`, ...), security headers, no session cookie, CORS, problem-details errors, and the OpenAPI document.
- `OidcJwtDecodersTest`: fail-closed and startup checks, and display names from the standard OIDC claims.
- `StationApiIntegrationTest`: bounding-box search, connector and power filters, stable ordering, truncation, and the box and limit checks.
- `JourneyApiIntegrationTest`: journey defaults and rounding, vehicle ownership in the body, cross-user `404`s, the status lifecycle and offline times, soft-delete tombstones, and versioned routes with a single selected route.
- `ChargingSessionApiIntegrationTest`: vehicle and journey ownership, station/connector consistency, the status lifecycle with stamped and offline times, late corrections, list ordering and the journey filter, `409` on a reused id, and soft-delete tombstones.
- `BatteryRecordApiIntegrationTest`: batch order and rounding, safe retries, all-or-nothing batches, ownership of every link (vehicle, journey, route), validation paths such as `records[1].vehicleId`, time windows, `truncated`, the latest reading, and append-only reads.
- `ApiErrorHandlingIntegrationTest`: malformed JSON, wrong types, `405`/`415`, and an unexpected failure as a generic `500`, none of them leaking parser, exception or internal details.
- `ProfileApiIntegrationTest`, `VehicleApiIntegrationTest`: lazy profile provisioning, cross-user isolation (`404`), owner taken only from the token, default-vehicle switching, validation, `409` conflicts, VIN unique per owner without revealing other accounts' VINs, soft delete, and the read-only spec catalog. Tokens are signed with an in-memory ES256 key and verified by the production decoder.
- `CatalogAndUpgradeMigrationIntegrationTest`: the V7 catalogue (30 rows, 68 sources, every row traceable, no duplicate identity, range always with its cycle, unpublished and disputed values null, superseded figures kept as evidence), the new constraints, and an upgrade of a populated `V5` database to `V7` that keeps every row.
- `BatterySpecCatalogApiIntegrationTest`: catalogue retrieval with sources, `make`/`model` filters and ordering for variant selection, association of a vehicle with a catalogue spec, and invalid spec ids.
- `AccountDeletionApiIntegrationTest`: full cascade, other users untouched, confirmation and authentication required, idempotent retry, deletion without a profile, `403` for every later request, and full rollback on a database failure.
- `RequestSizeLimitIntegrationTest`, `RequestSizeLimitFilterTest`: `413` for declared and for streamed oversized bodies.

These tests never touch `evora-postgres-dev`, Keycloak, or the local volumes.

### Live end-to-end check (optional)

`e2e/Run-Phase3E2E.ps1` starts a throwaway PostgreSQL 17, a throwaway Keycloak 26.8.2 with the committed realm and
the built API jar, then drives real sign-up, PKCE sign-in, the API flows and the two-step account deletion through
Python clients. Passwords are random and held in memory; it never touches `evora-postgres-dev`, `.env` or any named
volume. Requires Docker, Python 3 and a built jar:

```powershell
.\mvnw.cmd -B clean verify
powershell -ExecutionPolicy Bypass -File e2e\Run-Phase3E2E.ps1
```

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
