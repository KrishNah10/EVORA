# EVORA — Relational Database Architecture

- **Document Status:** Phase 2 — Implemented (Flyway `V2`–`V5`, JPA entities and repositories, PostgreSQL 17 integration tests). Implementation notes: section 9. Phase 3 changes (`V6` schema, `V7` catalogue data): section 10.
- **Platform change (Phase 3):** EVORA no longer uses Supabase. Identity moved to a self-hosted Keycloak realm, and the database is plain PostgreSQL 17. The schema is unchanged; only the `auth.users` link and the Supabase role setup were dropped. Production hosting is still to be decided.
- **Database:** PostgreSQL 17 (local: Docker `evora_dev`, schema `evora`, single login `evora_app`)
- **Identity:** Keycloak (OpenID Connect), realm `evora`
- **Migration Tool:** Flyway (`src/main/resources/db/migration`)
- **Backend Runtime:** Spring Boot 4.2.0 + Spring Security OAuth2 Resource Server + Spring Data JPA (`ddl-auto: validate`)
- **Future Offline Client Storage:** SQLite (React Native)

---

## 1. Architectural Objectives & Platform Alignment

EVORA is an **Offline-First Agentic EV Journey Planner** designed primarily for electric vehicles in India (2-wheelers, 3-wheelers, 4-wheelers, and commercial EVs). This design aligns the 9-entity normalized model with **Keycloak (OpenID Connect)**, **PostgreSQL 17**, **Spring Boot 4.2.0**, **Flyway**, and **future mobile SQLite storage**:

1. **Identity Delegation to Keycloak:** EVORA's database does not store passwords, OTP state, or manage independent email/phone authentication. Keycloak is the single source of truth for user identity (the token `sub`), while `evora.user_profiles` stores only application-specific profile preferences and sync metadata.
2. **Private `evora` Schema Behind Spring Boot:** All EVORA domain tables live in the private `evora` schema; `PUBLIC` has no access. React Native clients communicate exclusively with the Spring Boot REST API (and sync against local SQLite when offline) and never hold database credentials.
3. **End-to-End Ownership & Cross-Tenant Integrity:** Every user-owned table (`user_profiles`, `vehicles`, `journeys`, `charging_sessions`, `battery_consumption_records`) carries the authenticated user UUID (token `sub`) and enforces ownership both in Spring Boot services and at the PostgreSQL constraint layer via composite foreign keys.
4. **Offline-First Sync Readiness (SQLite <-> PostgreSQL):** All offline-mutable records use client-generatable `UUID` primary keys, UTC `TIMESTAMPTZ` event timestamps, `sync_version`, `client_updated_at`, and `deleted_at` soft-delete tombstones.
5. **Separation of Static Specs vs. Live Battery State:** Static EV specifications (`vehicle_battery_specs`) are strictly separated from individual vehicles (`vehicles`) and time-ordered battery state/consumption logs (`battery_consumption_records`).
6. **Provenance & Connectivity Agnosticism:** Every SoC reading, route, station availability state, and charging log records its provenance (`TELEMETRY_OBD`, `TELEMETRY_OEM`, `ESTIMATED`, `MANUAL`, `CPO_RECEIPT`, `OFFLINE_CACHE`), and `vehicles.telemetry_capability` defaults to `NONE`.

---

## 2. Authentication & Security Architecture

### 2.1 Authentication & Data Access Flow

```mermaid
flowchart LR
    Client["React Native App\n(Offline SQLite + Sync Queue)"]
    Keycloak["Keycloak\n(realm evora)"]
    SpringSec["Spring Boot 4.2.0\nSpring Security JWT Filter"]
    SpringApp["EVORA Domain Services\n& JPA Repositories"]
    AppRole["PostgreSQL login:\nevora_app"]
    EvoraSchema[("Private Schema:\nevora.*")]

    Client -->|"1. Sign in (code flow + PKCE)"| Keycloak
    Keycloak -->|"2. Signed access token (sub = user id)"| Client
    Client -->|"3. HTTPS + Bearer JWT"| SpringSec
    SpringSec -.->|"JWKS (public keys)"| Keycloak
    SpringSec -->|"4. Validate signature / iss / aud\nExtract UUID sub"| SpringApp
    SpringApp -->|"5. Ownership-scoped CRUD\n(HikariCP Pool)"| AppRole
    AppRole -->|"Flyway on startup + DML"| EvoraSchema
```

### 2.2 Security Invariants & Controls

| Security Layer | Responsibility & Design Rule |
|---|---|
| **Keycloak (realm `evora`)** | Manages sign-up, login, password hashing, brute-force protection and token issuance. Public client `evora-mobile` uses the authorization code flow with PKCE only. |
| **React Native Mobile Client** | Holds only the user's access/refresh tokens and local SQLite cache. **Never** receives PostgreSQL credentials or JDBC URLs. |
| **Spring Security (JWT Validation)** | OAuth 2.0 Resource Server validating signatures against the realm JWKS (RS256/ES256 only), `iss` (`<keycloak>/realms/evora`), `aud` containing `evora-api`, and expiration (`exp`). Fails closed when no JWKS URI is configured. |
| **User UUID Extraction** | Extracts `UUID.fromString(jwt.getSubject())` (`sub` claim) on every authenticated request. Request payloads and query parameters **must never** be trusted to supply or override `user_id`. |
| **Backend Ownership Enforcement** | Every repository query and service mutation scopes access by `authenticatedUserId` (e.g., `findByIdAndUserIdAndDeletedAtIsNull(...)`). Cross-entity links (e.g., creating a journey with a `vehicle_id`) verify ownership in the service layer and are backed by composite FKs in PostgreSQL. |
| **Private `evora` Schema** | Created by Flyway `V1`; `PUBLIC` holds no `USAGE` or `CREATE` on it. Only the API's login reaches it. |
| **Database Logins** | Locally, `evora_app` owns `evora`, runs Flyway on startup and serves the application. Separate migration (DDL) and runtime (DML-only) roles are a production-hardening item, to be designed with the production host. |

### 2.3 JDBC Pooling & Row-Level Security (RLS) Considerations

> [!IMPORTANT]
> Spring Boot HikariCP connections authenticate as one fixed database login and **do not carry the end user's identity**.

- **Why per-user RLS needs extra work:** A policy such as `USING (user_id = <current user>)` needs the user id inside the database session. Pooled connections do not have it unless it is injected per transaction.
- **EVORA Security Model:**
  1. **Primary Enforcement:** Private `evora` schema + Spring Security JWT validation + strict `authenticatedUserId` scoping in Spring Data JPA + PostgreSQL composite ownership FKs.
  2. **Optional Defense-in-Depth RLS (Future Hardening):** If RLS is enabled on `evora.*` tables later, the application login must **not** own the tables or hold `BYPASSRLS` (owners bypass RLS unless `FORCE ROW LEVEL SECURITY` is set); a Spring `@Transactional` / Hibernate aspect must execute `SELECT set_config('app.current_user_id', '<uuid>', true)` (transaction-local) before queries, with RLS policies checking `user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid`. Until then, RLS stays disabled on `evora.*`.

---

## 3. Database Naming & Precision Conventions

| Convention | Standard | Rationale |
|---|---|---|
| **Schema** | `evora` | Private namespace created in `V1__create_initial_schema.sql` |
| **Table & Column Names** | `snake_case`, plural table names | Standard PostgreSQL convention; avoids quoted identifiers |
| **Primary Keys** | `id UUID` | Enables collision-free offline creation in mobile SQLite; `user_profiles.id` is the Keycloak user id (token `sub`) |
| **Foreign Keys** | `<singular_entity>_id UUID` | Consistent join naming across tables and JPA mappings |
| **Constraints & Indexes** | `pk_<table>`, `fk_<table>_<ref>`, `uq_<table>_<col>`, `ck_<table>_<rule>`, `idx_<table>_<cols>` | Predictable Flyway DDL and PostgreSQL diagnostics |
| **Timestamps** | `TIMESTAMPTZ` (stored in UTC) | Consistent across client offline mutations, backend sync, and IST display conversion |
| **Status / Type Enums** | `VARCHAR(16..40)` + `CHECK` constraints | Migration-safe alternative to PostgreSQL native `ENUM`; maps cleanly to JPA `@Enumerated(EnumType.STRING)` |
| **Battery Capacity & Energy** | `NUMERIC(8, 3)` (kWh) | `0.001 kWh` (`1 Wh`) precision up to `99,999.999 kWh` |
| **State of Charge / Health** | `NUMERIC(5, 2)` (%) | `0.00` to `100.00` percent |
| **Distance** | `NUMERIC(10, 3)` (km) | Meter-level precision in kilometers |
| **Efficiency / Consumption** | `NUMERIC(8, 3)` (Wh/km) | Canonical unit supporting 2W (`~30–45 Wh/km`) and 4W (`~120–220 Wh/km`) EVs |
| **Charging Power** | `NUMERIC(7, 2)` (kW) | Covers `3.30 kW` AC through `350.00+ kW` DC chargers |
| **Coordinates** | `NUMERIC(9, 6)` (WGS84 lat/lng) | ~11 cm precision without requiring PostGIS in Phase 2 |
| **Currency** | `NUMERIC(10, 2)` / `NUMERIC(8, 2)` (INR) | Monetary precision for session costs and per-kWh tariffs |

---

## 4. Updated Entity-Relationship Diagram

```mermaid
erDiagram
    AUTH_USERS ||--|| USER_PROFILES : identifies
    USER_PROFILES ||--o{ VEHICLES : owns
    VEHICLE_BATTERY_SPECS ||--o{ VEHICLES : defines_spec_for
    USER_PROFILES ||--o{ JOURNEYS : plans
    VEHICLES ||--o{ JOURNEYS : used_in
    JOURNEYS ||--o{ JOURNEY_ROUTES : has_routes
    CHARGING_STATIONS ||--|{ CHARGING_CONNECTORS : provides
    USER_PROFILES ||--o{ CHARGING_SESSIONS : logs
    VEHICLES ||--o{ CHARGING_SESSIONS : charges
    JOURNEYS |o--o{ CHARGING_SESSIONS : includes_stop
    CHARGING_STATIONS |o--o{ CHARGING_SESSIONS : hosts
    CHARGING_CONNECTORS |o--o{ CHARGING_SESSIONS : supplies
    USER_PROFILES ||--o{ BATTERY_CONSUMPTION_RECORDS : owns
    VEHICLES ||--o{ BATTERY_CONSUMPTION_RECORDS : records
    JOURNEYS |o--o{ BATTERY_CONSUMPTION_RECORDS : tracks
    JOURNEY_ROUTES |o--o{ BATTERY_CONSUMPTION_RECORDS : evaluates

    AUTH_USERS {
        uuid id PK
    }

    USER_PROFILES {
        uuid id PK_FK
        varchar display_name
        varchar preferred_distance_unit
        varchar preferred_currency
        varchar timezone
        bigint sync_version
        timestamptz client_updated_at
        timestamptz created_at
        timestamptz updated_at
    }

    VEHICLE_BATTERY_SPECS {
        uuid id PK
        varchar make
        varchar model
        varchar variant
        smallint model_year
        varchar vehicle_category
        decimal nominal_capacity_kwh
        decimal usable_capacity_kwh
        decimal rated_range_km
        decimal baseline_efficiency_wh_per_km
        decimal max_ac_charge_kw
        decimal max_dc_charge_kw
        varchar primary_connector_type
        varchar secondary_connector_type
        varchar battery_chemistry
        decimal nominal_voltage_v
        boolean is_verified_catalog
        timestamptz created_at
        timestamptz updated_at
    }

    VEHICLES {
        uuid id PK
        uuid user_id FK
        uuid battery_spec_id FK
        varchar nickname
        varchar registration_number
        varchar vin UK
        varchar telemetry_capability
        varchar telemetry_provider
        decimal min_reserve_soc_pct
        decimal target_charge_soc_pct
        boolean is_default
        varchar vehicle_status
        bigint sync_version
        timestamptz client_updated_at
        timestamptz deleted_at
        timestamptz created_at
        timestamptz updated_at
    }

    CHARGING_STATIONS {
        uuid id PK
        varchar external_source
        varchar external_station_id
        varchar name
        varchar operator_name
        decimal latitude
        decimal longitude
        varchar address_line
        varchar city
        varchar state
        varchar postal_code
        varchar country_code
        varchar access_type
        varchar operational_status
        boolean is_24x7
        varchar availability_source
        timestamptz last_status_synced_at
        timestamptz created_at
        timestamptz updated_at
    }

    CHARGING_CONNECTORS {
        uuid id PK
        uuid station_id FK
        varchar connector_code
        varchar connector_type
        varchar power_type
        decimal max_power_kw
        decimal max_voltage_v
        decimal max_amperage_a
        decimal tariff_per_kwh_inr
        varchar availability_status
        varchar status_source
        timestamptz last_status_synced_at
        timestamptz created_at
        timestamptz updated_at
    }

    JOURNEYS {
        uuid id PK
        uuid user_id FK
        uuid vehicle_id FK
        varchar title
        varchar origin_name
        decimal origin_latitude
        decimal origin_longitude
        varchar destination_name
        decimal destination_latitude
        decimal destination_longitude
        decimal initial_soc_pct
        varchar initial_soc_source
        decimal target_arrival_soc_pct
        timestamptz planned_departure_at
        timestamptz actual_started_at
        timestamptz actual_completed_at
        varchar journey_status
        boolean offline_created
        bigint sync_version
        timestamptz client_updated_at
        timestamptz deleted_at
        timestamptz created_at
        timestamptz updated_at
    }

    JOURNEY_ROUTES {
        uuid id PK
        uuid journey_id FK
        integer route_version
        varchar route_source
        decimal total_distance_km
        integer estimated_duration_minutes
        decimal estimated_energy_kwh
        decimal estimated_arrival_soc_pct
        integer predicted_charging_stops
        text encoded_polyline
        jsonb waypoints_summary_json
        varchar confidence_level
        boolean is_selected
        bigint sync_version
        timestamptz client_updated_at
        timestamptz deleted_at
        timestamptz created_at
        timestamptz updated_at
    }

    CHARGING_SESSIONS {
        uuid id PK
        uuid user_id FK
        uuid vehicle_id FK
        uuid journey_id FK
        uuid station_id FK
        uuid connector_id FK
        varchar ad_hoc_location_name
        varchar session_status
        varchar data_source
        timestamptz started_at
        timestamptz ended_at
        decimal start_soc_pct
        decimal end_soc_pct
        decimal energy_delivered_kwh
        decimal peak_power_kw
        decimal total_cost_inr
        bigint sync_version
        timestamptz client_updated_at
        timestamptz deleted_at
        timestamptz created_at
        timestamptz updated_at
    }

    BATTERY_CONSUMPTION_RECORDS {
        uuid id PK
        uuid user_id FK
        uuid vehicle_id FK
        uuid journey_id FK
        uuid journey_route_id FK
        timestamptz recorded_at
        varchar data_source
        decimal soc_pct
        decimal soh_pct
        decimal estimated_remaining_range_km
        decimal odometer_km
        decimal distance_delta_km
        decimal energy_consumed_kwh
        decimal avg_consumption_wh_per_km
        decimal battery_temp_celsius
        decimal ambient_temp_celsius
        decimal latitude
        decimal longitude
        bigint sync_version
        timestamptz client_updated_at
        timestamptz created_at
        timestamptz updated_at
    }
```

---

## 5. Entity Specifications

### 5.1 `evora.user_profiles` (Replaces `evora.users`)
Stores EVORA-specific driver profile and preference settings keyed by the authenticated user UUID (token `sub`). Authentication credentials, email/phone verification, and account lockout state remain exclusively in Keycloak.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | `PK`; equals the Keycloak user id. No foreign key: identities live outside this database |
| `display_name` | `VARCHAR(120)` | NO | — | Driver display name in the EVORA UI |
| `preferred_distance_unit` | `VARCHAR(10)` | NO | `'KM'` | `CHECK` in (`KM`, `MI`) |
| `preferred_currency` | `VARCHAR(3)` | NO | `'INR'` | ISO 4217 currency code |
| `timezone` | `VARCHAR(64)` | NO | `'Asia/Kolkata'` | IANA timezone identifier for local schedule formatting |
| `sync_version` | `BIGINT` | NO | `1` | Optimistic sync version for offline preference edits |
| `client_updated_at` | `TIMESTAMPTZ` | YES | `NULL` | Last client-side preference mutation timestamp |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last modification timestamp (UTC) |

**Why there is no identity foreign key:** Keycloak keeps its users in its own store, so the database cannot reference them. `user_profiles` is the root of all user-owned data instead. (Under the former Supabase design, a privileged step attached `user_profiles.id -> auth.users(id)` after `V2`; that step no longer exists.)

**Lifecycle & Deletion Behavior:**
- **Provisioning:** Spring Boot lazily creates the `evora.user_profiles` row on the user's first authenticated API call (using the validated JWT `sub` UUID; `INSERT ... ON CONFLICT DO NOTHING`, so concurrent first calls are safe).
- **Deletion (`ON DELETE CASCADE`):** Deleting a `user_profiles` row cascades through user-owned EVORA records (`vehicles`, `journeys`, `charging_sessions`, `battery_consumption_records`). Removing a user from Keycloak does **not** delete their EVORA data by itself. The account-deletion flow (Phase 3, decision D2) deletes the profile through `DELETE /api/v1/me` first and records the subject in `evora.deleted_accounts` (section 10.3); see `docs/ACCOUNT_DELETION.md`.

---

### 5.2 `evora.vehicle_battery_specs` (Vehicle Battery Specifications)
Normalized static EV battery and charging capability catalog. Shared across vehicles; contains zero user-specific or live battery state.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `make` | `VARCHAR(80)` | NO | — | Manufacturer (e.g., `Tata`, `MG`, `Mahindra`, `Ather`) |
| `model` | `VARCHAR(100)` | NO | — | Vehicle model (e.g., `Nexon.ev`, `450X`) |
| `variant` | `VARCHAR(100)` | YES | `NULL` | Trim / battery pack variant (e.g., `LR`, `3.7 kWh`) |
| `model_year` | `SMALLINT` | YES | `NULL` | `CHECK (model_year BETWEEN 2010 AND 2100)` |
| `vehicle_category` | `VARCHAR(20)` | NO | — | `CHECK` in (`TWO_WHEELER`, `THREE_WHEELER`, `FOUR_WHEELER`, `COMMERCIAL`) |
| `nominal_capacity_kwh` | `NUMERIC(8, 3)` | NO | — | Gross battery capacity (`> 0`) |
| `usable_capacity_kwh` | `NUMERIC(8, 3)` | YES (since `V6`) | `NULL` | Net usable energy (`> 0` and `<= nominal_capacity_kwh`); `NULL` = not published |
| `rated_range_km` | `NUMERIC(10, 3)` | YES | `NULL` | Claimed ARAI/MIDC/WLTP range (`> 0`) |
| `baseline_efficiency_wh_per_km` | `NUMERIC(8, 3)` | YES (since `V6`) | `NULL` | Reference consumption baseline (`> 0`); `NULL` = not published |
| `max_ac_charge_kw` | `NUMERIC(7, 2)` | YES | `NULL` | Max AC charge power (`>= 0`) |
| `max_dc_charge_kw` | `NUMERIC(7, 2)` | YES | `NULL` | Max DC fast charge power (`>= 0`) |
| `primary_connector_type` | `VARCHAR(32)` | YES (since `V6`) | `NULL` | `CHECK` in (`TYPE_2`, `CCS2`, `CHADEMO`, `GB_T`, `BHARAT_AC_001`, `BHARAT_DC_001`, `IS_17017_2_6`, `PROPRIETARY_2W`) |
| `secondary_connector_type` | `VARCHAR(32)` | YES | `NULL` | Same connector enum set |
| `battery_chemistry` | `VARCHAR(32)` | YES | `NULL` | `CHECK` in (`LFP`, `NMC`, `NCA`, `LTO`, `OTHER`) |
| `nominal_voltage_v` | `NUMERIC(6, 2)` | YES | `NULL` | Nominal pack voltage (`> 0`) |
| `is_verified_catalog` | `BOOLEAN` | NO | `false` | `true` for curated catalog specs; `false` for custom specs |
| `generation` | `VARCHAR(80)` | YES | `NULL` | *(V6)* Manufacturer generation/launch label; part of the catalogue identity |
| `drive_layout` | `VARCHAR(10)` | YES | `NULL` | *(V6)* `CHECK` in (`FWD`, `RWD`, `AWD`); part of the catalogue identity |
| `range_test_cycle` | `VARCHAR(80)` | YES | `NULL` | *(V6)* Test cycle as published for `rated_range_km`; verified rows with a range must have it |
| `launched_on` | `DATE` | YES | `NULL` | *(V6)* `CHECK (launched_on >= 2000-01-01)` |
| `variant_names` | `VARCHAR(300)` | YES | `NULL` | *(V6)* Manufacturer variant names that use this pack |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Indexes & Unique Constraints:**
- Partial unique index `uq_vehicle_battery_specs_catalog` (redefined in `V6`) on `(LOWER(make), LOWER(model), LOWER(COALESCE(generation, '')), COALESCE(drive_layout, ''), nominal_capacity_kwh, COALESCE(model_year, 0)) WHERE is_verified_catalog = true`. The free-text `variant` is no longer part of the key. Before `V6` it was `(LOWER(make), LOWER(model), LOWER(COALESCE(variant, '')), COALESCE(model_year, 0))`.
- Index `idx_vehicle_battery_specs_category_make` on `(vehicle_category, make, model)`.

---

### 5.3 `evora.vehicles` (Vehicle)
Represents an individual user-owned EV. Does not store live SoC or duplicate static battery specs.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `user_id` | `UUID` | NO | — | FK -> `user_profiles(id) ON DELETE CASCADE` |
| `battery_spec_id` | `UUID` | NO | — | FK -> `vehicle_battery_specs(id) ON DELETE RESTRICT` |
| `nickname` | `VARCHAR(80)` | NO | — | User-assigned label |
| `registration_number` | `VARCHAR(20)` | YES | `NULL` | Optional Indian license plate |
| `vin` | `VARCHAR(32)` | YES | `NULL` | Optional Vehicle Identification Number |
| `telemetry_capability` | `VARCHAR(24)` | NO | `'NONE'` | `CHECK` in (`NONE`, `OBD_BLE`, `OEM_CLOUD_API`, `HYBRID`) |
| `telemetry_provider` | `VARCHAR(60)` | YES | `NULL` | Adapter/OEM integration identifier; `NULL` when `telemetry_capability = 'NONE'` |
| `min_reserve_soc_pct` | `NUMERIC(5, 2)` | NO | `15.00` | Safety SoC buffer (`0.00`–`50.00`) |
| `target_charge_soc_pct` | `NUMERIC(5, 2)` | NO | `80.00` | Default fast-charge stop target (`50.00`–`100.00`) |
| `is_default` | `BOOLEAN` | NO | `false` | Default vehicle for journey planning |
| `vehicle_status` | `VARCHAR(20)` | NO | `'ACTIVE'` | `CHECK` in (`ACTIVE`, `ARCHIVED`) |
| `sync_version` | `BIGINT` | NO | `1` | Optimistic offline sync version |
| `client_updated_at` | `TIMESTAMPTZ` | YES | `NULL` | Last client-side mutation timestamp |
| `deleted_at` | `TIMESTAMPTZ` | YES | `NULL` | Soft-delete tombstone |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Indexes & Unique Constraints:**
- Unique constraint `uq_vehicles_user_id_id` on `(user_id, id)` (enables composite ownership FKs from child tables).
- Partial unique index `uq_vehicles_user_vin` on `(user_id, vin) WHERE vin IS NOT NULL AND deleted_at IS NULL` (since `V6`; it replaced the global `uq_vehicles_vin`, whose `409` revealed that another account had registered a VIN).
- Partial unique index `uq_vehicles_user_default` on `(user_id) WHERE is_default = true AND deleted_at IS NULL`.
- Index `idx_vehicles_user_status` on `(user_id, vehicle_status) WHERE deleted_at IS NULL`.
- Index `idx_vehicles_battery_spec` on `(battery_spec_id)`.

---

### 5.4 `evora.charging_stations` (Charging Station)
Shared reference catalog of EV charging locations cached for offline-first routing and refreshed when connectivity is available.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `external_source` | `VARCHAR(40)` | YES | `NULL` | Upstream source (`OCPI`, `OPEN_CHARGE_MAP`, `CPO_FEED`, `USER_REPORTED`) |
| `external_station_id` | `VARCHAR(120)` | YES | `NULL` | Upstream identifier for idempotent feed sync |
| `name` | `VARCHAR(160)` | NO | — | Station display name |
| `operator_name` | `VARCHAR(120)` | YES | `NULL` | CPO name |
| `latitude` | `NUMERIC(9, 6)` | NO | — | `CHECK (latitude BETWEEN -90 AND 90)` |
| `longitude` | `NUMERIC(9, 6)` | NO | — | `CHECK (longitude BETWEEN -180 AND 180)` |
| `address_line` | `VARCHAR(255)` | YES | `NULL` | Street/highway landmark address |
| `city` | `VARCHAR(100)` | YES | `NULL` | City or town |
| `state` | `VARCHAR(100)` | YES | `NULL` | State / Union Territory |
| `postal_code` | `VARCHAR(20)` | YES | `NULL` | PIN code |
| `country_code` | `VARCHAR(2)` | NO | `'IN'` | ISO 3166-1 alpha-2 |
| `access_type` | `VARCHAR(24)` | NO | `'PUBLIC'` | `CHECK` in (`PUBLIC`, `SEMI_PUBLIC`, `PRIVATE`, `RESTRICTED`) |
| `operational_status` | `VARCHAR(24)` | NO | `'UNKNOWN'` | `CHECK` in (`OPERATIONAL`, `MAINTENANCE`, `OFFLINE`, `PLANNED`, `UNKNOWN`) |
| `is_24x7` | `BOOLEAN` | YES | `NULL` | 24-hour availability flag |
| `availability_source` | `VARCHAR(24)` | NO | `'ESTIMATED'` | `CHECK` in (`LIVE_TELEMETRY`, `CACHED_FEED`, `COMMUNITY_REPORTED`, `ESTIMATED`) |
| `last_status_synced_at` | `TIMESTAMPTZ` | YES | `NULL` | Timestamp of last availability sync |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Indexes & Unique Constraints:**
- Partial unique index `uq_charging_stations_external` on `(external_source, external_station_id) WHERE external_source IS NOT NULL AND external_station_id IS NOT NULL`.
- Index `idx_charging_stations_geo` on `(latitude, longitude)`.
- Index `idx_charging_stations_region_status` on `(state, city, operational_status)`.

---

### 5.5 `evora.charging_connectors` (Charging Connector)
Normalized EVSE/connector definitions belonging to a `charging_stations` site.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `station_id` | `UUID` | NO | — | FK -> `charging_stations(id) ON DELETE CASCADE` |
| `connector_code` | `VARCHAR(40)` | NO | — | Local EVSE/gun identifier within station |
| `connector_type` | `VARCHAR(32)` | NO | — | `CHECK` in (`TYPE_2`, `CCS2`, `CHADEMO`, `GB_T`, `BHARAT_AC_001`, `BHARAT_DC_001`, `IS_17017_2_6`, `PROPRIETARY_2W`) |
| `power_type` | `VARCHAR(16)` | NO | — | `CHECK` in (`AC_1_PHASE`, `AC_3_PHASE`, `DC`) |
| `max_power_kw` | `NUMERIC(7, 2)` | NO | — | Rated power output (`> 0`) |
| `max_voltage_v` | `NUMERIC(6, 2)` | YES | `NULL` | Rated voltage (`> 0`) |
| `max_amperage_a` | `NUMERIC(6, 2)` | YES | `NULL` | Rated current (`> 0`) |
| `tariff_per_kwh_inr` | `NUMERIC(8, 2)` | YES | `NULL` | Energy tariff in INR (`>= 0`) |
| `availability_status` | `VARCHAR(24)` | NO | `'UNKNOWN'` | `CHECK` in (`AVAILABLE`, `OCCUPIED`, `OUT_OF_ORDER`, `RESERVED`, `UNKNOWN`) |
| `status_source` | `VARCHAR(24)` | NO | `'ESTIMATED'` | `CHECK` in (`LIVE_TELEMETRY`, `CACHED_FEED`, `COMMUNITY_REPORTED`, `ESTIMATED`) |
| `last_status_synced_at` | `TIMESTAMPTZ` | YES | `NULL` | Last status sync timestamp |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Indexes & Unique Constraints:**
- Unique constraint `uq_charging_connectors_station_code` on `(station_id, connector_code)`.
- Unique constraint `uq_charging_connectors_station_id` on `(station_id, id)` (supports composite FK validation from `charging_sessions`).
- Index `idx_charging_connectors_type_power` on `(connector_type, max_power_kw, availability_status)`.

---

### 5.6 `evora.journeys` (Journey)
User-planned or offline-initiated EV trip tied to one owned `vehicle`.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `user_id` | `UUID` | NO | — | FK -> `user_profiles(id) ON DELETE CASCADE` |
| `vehicle_id` | `UUID` | NO | — | FK -> `vehicles(id)` (backed by composite ownership FK `(user_id, vehicle_id) -> vehicles(user_id, id)`) |
| `title` | `VARCHAR(160)` | YES | `NULL` | Optional trip title |
| `origin_name` | `VARCHAR(180)` | NO | — | Origin label |
| `origin_latitude` | `NUMERIC(9, 6)` | NO | — | `CHECK (origin_latitude BETWEEN -90 AND 90)` |
| `origin_longitude` | `NUMERIC(9, 6)` | NO | — | `CHECK (origin_longitude BETWEEN -180 AND 180)` |
| `destination_name` | `VARCHAR(180)` | NO | — | Destination label |
| `destination_latitude` | `NUMERIC(9, 6)` | NO | — | `CHECK (destination_latitude BETWEEN -90 AND 90)` |
| `destination_longitude` | `NUMERIC(9, 6)` | NO | — | `CHECK (destination_longitude BETWEEN -180 AND 180)` |
| `initial_soc_pct` | `NUMERIC(5, 2)` | NO | — | Starting SoC (`0.00`–`100.00`) |
| `initial_soc_source` | `VARCHAR(24)` | NO | — | `CHECK` in (`TELEMETRY_OBD`, `TELEMETRY_OEM`, `ESTIMATED`, `MANUAL`) |
| `target_arrival_soc_pct` | `NUMERIC(5, 2)` | NO | — | Target arrival SoC (`0.00`–`100.00`) |
| `planned_departure_at` | `TIMESTAMPTZ` | YES | `NULL` | Scheduled departure time |
| `actual_started_at` | `TIMESTAMPTZ` | YES | `NULL` | Actual trip start time |
| `actual_completed_at` | `TIMESTAMPTZ` | YES | `NULL` | Actual trip end time (`>= actual_started_at` when both non-null) |
| `journey_status` | `VARCHAR(24)` | NO | `'PLANNED'` | `CHECK` in (`PLANNED`, `ACTIVE`, `PAUSED`, `COMPLETED`, `CANCELLED`, `RECOVERED_OFFLINE`) |
| `offline_created` | `BOOLEAN` | NO | `false` | Flags journeys initiated while offline |
| `sync_version` | `BIGINT` | NO | `1` | Optimistic offline sync version |
| `client_updated_at` | `TIMESTAMPTZ` | YES | `NULL` | Last client-side mutation timestamp |
| `deleted_at` | `TIMESTAMPTZ` | YES | `NULL` | Soft-delete tombstone |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Constraints & Indexes:**
- Unique constraint `uq_journeys_user_id_id` on `(user_id, id)` (supports composite ownership FKs from `charging_sessions` and `battery_consumption_records`).
- Composite FK `fk_journeys_user_vehicle`: `(user_id, vehicle_id) REFERENCES evora.vehicles(user_id, id) ON DELETE CASCADE`.
- Index `idx_journeys_user_status_updated` on `(user_id, journey_status, updated_at DESC) WHERE deleted_at IS NULL`.
- Index `idx_journeys_vehicle` on `(vehicle_id) WHERE deleted_at IS NULL`.

---

### 5.7 `evora.journey_routes` (Journey Route)
Candidate, selected, or offline-recalculated route snapshots for a `Journey`.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `journey_id` | `UUID` | NO | — | FK -> `journeys(id) ON DELETE CASCADE` |
| `route_version` | `INTEGER` | NO | `1` | Monotonic version per journey (`>= 1`) |
| `route_source` | `VARCHAR(24)` | NO | — | `CHECK` in (`ONLINE_PLANNER`, `OFFLINE_CACHE`, `AGENTIC_REROUTE`, `MANUAL`) |
| `total_distance_km` | `NUMERIC(10, 3)` | NO | — | Total route distance (`>= 0`) |
| `estimated_duration_minutes` | `INTEGER` | NO | — | Estimated drive + charge duration (`>= 0`) |
| `estimated_energy_kwh` | `NUMERIC(8, 3)` | NO | — | Estimated trip energy (`>= 0`) |
| `estimated_arrival_soc_pct` | `NUMERIC(5, 2)` | NO | — | Estimated arrival SoC (`0.00`–`100.00`) |
| `predicted_charging_stops` | `INTEGER` | NO | `0` | Predicted stop count (`>= 0`) |
| `encoded_polyline` | `TEXT` | YES | `NULL` | Compressed route geometry for offline navigation |
| `waypoints_summary_json` | `JSONB` | YES | `NULL` | Planned waypoint/stop metadata |
| `confidence_level` | `VARCHAR(16)` | NO | `'MEDIUM'` | `CHECK` in (`HIGH`, `MEDIUM`, `LOW`) |
| `is_selected` | `BOOLEAN` | NO | `false` | Active route flag (avoids circular FK from `journeys`) |
| `sync_version` | `BIGINT` | NO | `1` | Optimistic offline sync version |
| `client_updated_at` | `TIMESTAMPTZ` | YES | `NULL` | Last client-side mutation timestamp |
| `deleted_at` | `TIMESTAMPTZ` | YES | `NULL` | Soft-delete tombstone |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Indexes & Unique Constraints:**
- Unique constraint `uq_journey_routes_journey_version` on `(journey_id, route_version)`.
- Unique constraint `uq_journey_routes_journey_id_id` on `(journey_id, id)` (supports composite FK validation from `battery_consumption_records`).
- Partial unique index `uq_journey_routes_selected` on `(journey_id) WHERE is_selected = true AND deleted_at IS NULL`.

---

### 5.8 `evora.charging_sessions` (Charging Session)
Planned, active, or completed charging events linked to the authenticated user and owned vehicle, optionally linked to a journey, station, and connector.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `user_id` | `UUID` | NO | — | FK -> `user_profiles(id) ON DELETE CASCADE` |
| `vehicle_id` | `UUID` | NO | — | Owned vehicle (`(user_id, vehicle_id) -> vehicles(user_id, id)`) |
| `journey_id` | `UUID` | YES | `NULL` | Optional owned journey (`(user_id, journey_id) -> journeys(user_id, id)`) |
| `station_id` | `UUID` | YES | `NULL` | Optional FK -> `charging_stations(id) ON DELETE SET NULL` |
| `connector_id` | `UUID` | YES | `NULL` | Optional connector (`(station_id, connector_id) -> charging_connectors(station_id, id)`) |
| `ad_hoc_location_name` | `VARCHAR(160)` | YES | `NULL` | Descriptive label when `station_id IS NULL` (e.g., home AC charger) |
| `session_status` | `VARCHAR(24)` | NO | `'PLANNED'` | `CHECK` in (`PLANNED`, `IN_PROGRESS`, `COMPLETED`, `ABORTED`, `FAILED`) |
| `data_source` | `VARCHAR(24)` | NO | — | `CHECK` in (`TELEMETRY`, `CPO_RECEIPT`, `ESTIMATED`, `MANUAL`) |
| `started_at` | `TIMESTAMPTZ` | YES | `NULL` | Session start time |
| `ended_at` | `TIMESTAMPTZ` | YES | `NULL` | Session end time (`>= started_at` when both non-null) |
| `start_soc_pct` | `NUMERIC(5, 2)` | YES | `NULL` | Starting SoC (`0.00`–`100.00`) |
| `end_soc_pct` | `NUMERIC(5, 2)` | YES | `NULL` | Ending SoC (`0.00`–`100.00`) |
| `energy_delivered_kwh` | `NUMERIC(8, 3)` | YES | `NULL` | Energy delivered (`>= 0`) |
| `peak_power_kw` | `NUMERIC(7, 2)` | YES | `NULL` | Peak charging power (`>= 0`) |
| `total_cost_inr` | `NUMERIC(10, 2)` | YES | `NULL` | Session cost in INR (`>= 0`) |
| `sync_version` | `BIGINT` | NO | `1` | Optimistic offline sync version |
| `client_updated_at` | `TIMESTAMPTZ` | YES | `NULL` | Last client-side mutation timestamp |
| `deleted_at` | `TIMESTAMPTZ` | YES | `NULL` | Soft-delete tombstone |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Constraints & Indexes:**
- `fk_charging_sessions_user_vehicle`: `(user_id, vehicle_id) REFERENCES evora.vehicles(user_id, id) ON DELETE CASCADE`.
- `fk_charging_sessions_user_journey`: `(user_id, journey_id) REFERENCES evora.journeys(user_id, id) ON DELETE SET NULL` (`MATCH SIMPLE` allows `journey_id IS NULL` while enforcing same-user ownership when non-null).
- `fk_charging_sessions_station`: `(station_id) -> evora.charging_stations(id) ON DELETE SET NULL`.
- `fk_charging_sessions_station_connector`: composite `(station_id, connector_id) -> evora.charging_connectors(station_id, id) ON DELETE SET NULL (connector_id)` (connector must belong to the referenced station).
- `fk_charging_sessions_connector`: `(connector_id) -> evora.charging_connectors(id) ON DELETE SET NULL`. This carries the delete action independently of `station_id`: during a station delete, `station_id` may already be `NULL` when the cascaded connector delete runs, and the composite (`MATCH SIMPLE`) action would then no longer match.
- `ck_charging_sessions_connector_requires_station` (`connector_id IS NULL OR station_id IS NOT NULL`) is a **`DEFERRABLE INITIALLY DEFERRED` constraint trigger**, not a `CHECK`. An immediate `CHECK` aborts station deletes, because PostgreSQL queues the cascaded `SET NULL (connector_id)` after `SET NULL (station_id)`. Found and fixed by integration testing; see risk 7.2.
- Indexes: `idx_charging_sessions_user_started (user_id, started_at DESC) WHERE deleted_at IS NULL`, `idx_charging_sessions_vehicle_started (vehicle_id, started_at DESC) WHERE deleted_at IS NULL`, `idx_charging_sessions_journey (journey_id) WHERE journey_id IS NOT NULL AND deleted_at IS NULL`, `idx_charging_sessions_station (station_id) WHERE station_id IS NOT NULL`, `idx_charging_sessions_connector (connector_id) WHERE connector_id IS NOT NULL`.

---

### 5.9 `evora.battery_consumption_records` (Battery Consumption Records)
Time-ordered live/historical battery state and segment consumption records. Carries `user_id` directly alongside `vehicle_id` (enforced via composite FK) so ownership checks and time-series queries do not require joining `vehicles`.

| Column | Type | Null | Default | Constraints / Purpose |
|---|---|---|---|---|
| `id` | `UUID` | NO | — | PK |
| `user_id` | `UUID` | NO | — | FK -> `user_profiles(id) ON DELETE CASCADE` (direct owner UUID) |
| `vehicle_id` | `UUID` | NO | — | Owned vehicle (`(user_id, vehicle_id) -> vehicles(user_id, id)`) |
| `journey_id` | `UUID` | YES | `NULL` | Optional owned journey (`(user_id, journey_id) -> journeys(user_id, id)`) |
| `journey_route_id` | `UUID` | YES | `NULL` | Optional route (`(journey_id, journey_route_id) -> journey_routes(journey_id, id)`) |
| `recorded_at` | `TIMESTAMPTZ` | NO | — | Observation/estimate timestamp on client or vehicle |
| `data_source` | `VARCHAR(24)` | NO | — | `CHECK` in (`TELEMETRY_OBD`, `TELEMETRY_OEM`, `ESTIMATED`, `MANUAL`) |
| `soc_pct` | `NUMERIC(5, 2)` | NO | — | Battery SoC at `recorded_at` (`0.00`–`100.00`) |
| `soh_pct` | `NUMERIC(5, 2)` | YES | `NULL` | Battery State of Health (`0.00`–`100.00`) |
| `estimated_remaining_range_km` | `NUMERIC(10, 3)` | YES | `NULL` | Remaining range estimate (`>= 0`) |
| `odometer_km` | `NUMERIC(10, 3)` | YES | `NULL` | Cumulative odometer (`>= 0`) |
| `distance_delta_km` | `NUMERIC(10, 3)` | YES | `NULL` | Segment distance (`>= 0`) |
| `energy_consumed_kwh` | `NUMERIC(8, 3)` | YES | `NULL` | Segment energy consumed (`>= 0`) |
| `avg_consumption_wh_per_km` | `NUMERIC(8, 3)` | YES | `NULL` | Observed/estimated efficiency (`>= 0`) |
| `battery_temp_celsius` | `NUMERIC(5, 2)` | YES | `NULL` | Pack temperature |
| `ambient_temp_celsius` | `NUMERIC(5, 2)` | YES | `NULL` | Ambient temperature |
| `latitude` | `NUMERIC(9, 6)` | YES | `NULL` | Optional snapshot latitude (`-90` to `90`) |
| `longitude` | `NUMERIC(9, 6)` | YES | `NULL` | Optional snapshot longitude (`-180` to `180`) |
| `sync_version` | `BIGINT` | NO | `1` | Offline sync version |
| `client_updated_at` | `TIMESTAMPTZ` | YES | `NULL` | Client-side timestamp |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Backend ingestion timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp |

**Constraints & Indexes:**
- `fk_battery_consumption_user_vehicle`: `(user_id, vehicle_id) REFERENCES evora.vehicles(user_id, id) ON DELETE CASCADE`.
- `fk_battery_consumption_user_journey`: `(user_id, journey_id) REFERENCES evora.journeys(user_id, id) ON DELETE SET NULL` (`MATCH SIMPLE`).
- `fk_battery_consumption_journey_route`: composite `(journey_id, journey_route_id) -> evora.journey_routes(journey_id, id) ON DELETE SET NULL (journey_route_id)`, plus `fk_battery_consumption_route`: `(journey_route_id) -> evora.journey_routes(id) ON DELETE SET NULL`. The latter has the same purpose as `fk_charging_sessions_connector`.
- `ck_battery_consumption_route_requires_journey` (`journey_route_id IS NULL OR journey_id IS NOT NULL`) is a **`DEFERRABLE INITIALLY DEFERRED` constraint trigger**, for the same reason as 5.8. It is **security-relevant**: with `journey_id NULL`, `MATCH SIMPLE` skips the composite FK, so without it a reading could reference another user's route.
- Indexes:
  - `idx_battery_consumption_vehicle_recorded` on `(vehicle_id, recorded_at DESC)`
  - `idx_battery_consumption_user_recorded` on `(user_id, recorded_at DESC)`
  - `idx_battery_consumption_journey_recorded` on `(journey_id, recorded_at ASC) WHERE journey_id IS NOT NULL`
  - `idx_battery_consumption_vehicle_source` on `(vehicle_id, data_source, recorded_at DESC)`
  - `idx_battery_consumption_journey_route` on `(journey_route_id) WHERE journey_route_id IS NOT NULL`

---

## 6. Database Ownership Model Summary

| Table | Classification | Ownership Key | Deletion Behavior |
|---|---|---|---|
| Keycloak user | Identity provider (external) | `sub` | Managed in Keycloak; not linked by a database FK |
| `evora.user_profiles` | User-Owned (root) | `id` = token `sub` | Root of the cascade; deleted by `DELETE /api/v1/me` |
| `evora.deleted_accounts` | Deletion tombstone (opaque subject only) | `subject_id` = token `sub` | Never deleted by the API; blocks tokens and profile re-creation for that subject |
| `evora.vehicles` | User-Owned | `user_id` -> `user_profiles(id)` | `ON DELETE CASCADE` from `user_profiles` |
| `evora.journeys` | User-Owned | `user_id`, `(user_id, vehicle_id)` | `ON DELETE CASCADE` from `vehicles` |
| `evora.journey_routes` | Journey-Owned | via `journey_id` -> `journeys(id)` | `ON DELETE CASCADE` from `journeys` |
| `evora.charging_sessions` | User-Owned | `user_id`, `(user_id, vehicle_id)`, optional `(user_id, journey_id)` | `ON DELETE CASCADE` from `vehicles`; `SET NULL` if `journey_id` or `station_id` deleted |
| `evora.battery_consumption_records` | User-Owned | `user_id`, `(user_id, vehicle_id)`, optional `(user_id, journey_id)` | `ON DELETE CASCADE` from `vehicles`; `SET NULL` if `journey_id` deleted |
| `evora.vehicle_battery_specs` | Shared Catalog | None (curated/shared) | `ON DELETE RESTRICT` when referenced by `vehicles` |
| `evora.vehicle_battery_spec_sources` | Shared Catalog provenance | via `battery_spec_id` | `ON DELETE CASCADE` from `vehicle_battery_specs` |
| `evora.charging_stations` & `charging_connectors` | Shared Infrastructure Catalog | None (shared) | `ON DELETE CASCADE` from station to connectors; `SET NULL` on historical sessions |

---

## 7. Architectural Review: Risks & Mitigations

1. **Identity Outside the Database:**
   - **Risk:** With identities in Keycloak, nothing in PostgreSQL stops a profile from outliving its Keycloak user, or a token for a brand-new user from creating a profile.
   - **Mitigation:** Profiles are created only from validated tokens of the configured realm and audience. Deleting a profile cascades through all user data. Since Phase 3 the API deletes the profile first, then the client runs Keycloak's `delete_account` action; `evora.deleted_accounts` refuses any profile re-creation and any request from a token issued before the deletion.
2. **Composite FK Deletion Interactions (`charging_sessions` & `battery_consumption_records`):**
   - **Risk:** If `ON DELETE SET NULL` is defined on `(user_id, journey_id)` in PostgreSQL, deleting a `journeys` row would attempt to set **both** `user_id` and `journey_id` to `NULL`, failing because `user_id` is `NOT NULL`!
   - **Mitigation (implemented and tested):** PostgreSQL 15+ column-list `ON DELETE SET NULL (journey_id)` on `fk_charging_sessions_user_journey` and `fk_battery_consumption_user_journey` nulls only `journey_id` and preserves `user_id`. Integration testing found a second-order interaction: deleting a station or journey cascades to its connectors or routes, and the cascaded child action is queued **after** the parent's own `SET NULL`. Two consequences: (a) the "connector requires station" and "route requires journey" rules cannot be immediate `CHECK` constraints, so they are deferred constraint triggers; (b) the composite FK's action no longer matches once the parent column is `NULL`, so the single-column FKs `fk_charging_sessions_connector` and `fk_battery_consumption_route` carry the delete action.
3. **Per-User RLS Over Pooled Connections:**
   - **Risk:** Policies that expect a per-user database identity see nothing on pooled Spring Boot connections.
   - **Mitigation:** Enforce ownership in Spring Security + JPA + composite FKs, and only introduce RLS later if paired with a transaction-local `set_config('app.current_user_id', ...)` interceptor and a non-owner application login.
4. **Offline Tombstone Consistency & Soft-Delete Propagation:**
   - **Risk:** Hard deletes on mobile SQLite or backend would break offline sync reconciliation.
   - **Mitigation:** `vehicles`, `journeys`, `journey_routes`, and `charging_sessions` use `deleted_at` soft-delete tombstones and `sync_version`. Partial unique indexes (`uq_vehicles_user_default`, `uq_vehicles_user_vin`, `uq_journey_routes_selected`) include `WHERE deleted_at IS NULL` so archived/deleted items do not block new active defaults.
5. **`battery_consumption_records` Volume Growth:**
   - **Risk:** Unbounded 1Hz telemetry inserts degrade query and sync performance.
   - **Mitigation:** Mobile SQLite downsamples/aggregates telemetry intervals before sync; `recorded_at` enables future monthly range partitioning without schema redesign.

---

## 8. Revised Flyway Migration Plan (Keeping `V1` Unchanged)

`V1__create_initial_schema.sql` remains **unchanged** (`CREATE SCHEMA IF NOT EXISTS evora;`). Flyway remains scoped strictly to `evora` (`spring.flyway.schemas: evora`).

| Migration | Target Scope | Notes |
|---|---|---|
| `V1__create_initial_schema.sql` *(Existing)* | Creates `evora` schema | Unchanged |
| `V2__create_user_profile_and_vehicle_tables.sql` | `evora.user_profiles`, `evora.vehicle_battery_specs`, `evora.vehicles` (`uq_vehicles_user_id_id`), indexes | `user_profiles` is the root table; no identity FK |
| `V3__create_charging_infrastructure_tables.sql` | `evora.charging_stations`, `evora.charging_connectors` (`uq_charging_connectors_station_id`), geo & status indexes | No `auth` dependency; shared catalog |
| `V4__create_journey_and_session_tables.sql` | `evora.journeys` (`uq_journeys_user_id_id`, composite `user_id, vehicle_id` FK), `evora.journey_routes` (`uq_journey_routes_journey_id_id`, partial unique `is_selected`), `evora.charging_sessions` (composite ownership and station/connector FKs, `ON DELETE SET NULL (journey_id)`, deferred connector-requires-station trigger) | Uses PostgreSQL 15+ column-list `ON DELETE SET NULL (journey_id)` |
| `V5__create_battery_consumption_table.sql` | `evora.battery_consumption_records` (direct `user_id`; composite `(user_id, vehicle_id)`, `(user_id, journey_id)` with `ON DELETE SET NULL (journey_id)`, and `(journey_id, journey_route_id)` FKs; deferred route-requires-journey trigger; time-series indexes) | Prepared for future `recorded_at` partitioning if needed |
| `V6__battery_spec_provenance_account_deletion_vin_privacy.sql` *(Phase 3)* | Catalogue provenance columns and `vehicle_battery_spec_sources`; `deleted_accounts`; per-owner VIN index | Additive or relaxing only; section 10 |
| `V7__seed_tata_mahindra_battery_spec_catalog.sql` *(Phase 3)* | Data only: 30 verified Tata Motors / Mahindra specs and 68 sources, fixed UUIDs | Generated by `docs/catalog/generator/gen.py`; plain `INSERT`s fail rather than duplicate |
| `V8+` *(Future Phases)* | Sync checkpoint/outbox tables, normalized `journey_route_stops` if needed, PostGIS spatial index, optional RLS hardening, further catalogue data | Incremental forward-only migrations |

---

## 9. Implementation Notes (Phase 2, Step 2)

| Topic | Decision | Rationale |
|---|---|---|
| Packages | `com.evora.backend.entity` (9 entities + 2 mapped superclasses), `entity.enums` (18 enums), `repository` (9 repositories) | Matches the existing layer-based packages (`controller`, `dto`, `service`) |
| Primary keys | Assigned `UUID`s; `BaseEntity` implements `Persistable<UUID>` | Offline clients create ids; Spring Data issues a direct `INSERT` instead of select-then-merge |
| Foreign keys in Java | Mapped as plain `UUID` columns (`userId`, `vehicleId`, ...), not `@ManyToOne` | Composite ownership FKs share `user_id`, which JPA associations cannot map without overlapping read-only columns; plain ids also avoid lazy-loading pitfalls and match sync payloads. Integrity is enforced by PostgreSQL |
| Enums | `@Enumerated(EnumType.STRING)` over `VARCHAR` + `CHECK` | Section 3 convention |
| Timestamps | `Instant` truncated to microseconds; `created_at`/`updated_at` set by JPA callbacks | Matches `timestamptz` precision; no database trigger functions needed |
| `sync_version` | Plain column defaulting to `1`, not JPA `@Version` | Conflict semantics belong to the Phase 4 sync protocol |
| `waypoints_summary_json` | `String` + `@ColumnTransformer(write = "?::jsonb")` | Stores real `jsonb` without adding a JSON mapping dependency |
| Repository surface | User-owned repositories extend `Repository` (not `JpaRepository`) and expose **only** owner-scoped finders plus `save`/`saveAndFlush`. Route reads join the owning journey | No unscoped `findById`/`findAll` that a Phase 3 service could misuse |
| Schema validation | Hibernate `ddl-auto: validate` passes for all nine entities against the migrated schema | Mapping drift fails application startup |

---

## 10. Phase 3 Changes (`V6`, `V7`)

Since Phase 3 there are 11 entities (`VehicleBatterySpecSource` and `DeletedAccount` added), 19 enums (`DriveLayout`) and 11 repositories.

### 10.1 Catalogue provenance (decision D1)

- `vehicle_battery_specs` gained `generation`, `drive_layout`, `range_test_cycle`, `launched_on` and `variant_names`. `usable_capacity_kwh`, `baseline_efficiency_wh_per_km` and `primary_connector_type` became nullable, because no manufacturer publishes usable capacity, an efficiency baseline would have to be invented, and not every official source states the connector.
- `ck_vehicle_battery_specs_range_cycle`: a verified row with `rated_range_km` must name its `range_test_cycle`.
- `evora.vehicle_battery_spec_sources` (`id`, `battery_spec_id` FK `ON DELETE CASCADE`, `source_url` `VARCHAR(1000)` matching `^https://[^\s]+$`, `source_title`, `publisher`, `published_on`, `verified_on` `NOT NULL`, `fields_covered`, `evidence_note`, timestamps). `UNIQUE (battery_spec_id, source_url)`; non-blank title, publisher and fields; `published_on <= verified_on`.
- `V7` seeds 30 rows (Tata Motors 19, Mahindra 11) with 68 sources, all verified on 2026-12-07. Disputed or unpublished values are `NULL`; the conflicting figures stay in `evidence_note`. Row-by-row evidence: `docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md`.

### 10.2 VIN privacy

`uq_vehicles_vin` (global) was replaced by `uq_vehicles_user_vin (user_id, vin)`. Two accounts may now register the same VIN; one account still cannot hold it twice among live vehicles.

### 10.3 Account deletion (decision D2)

- `evora.deleted_accounts (subject_id UUID PK, deleted_at TIMESTAMPTZ NOT NULL DEFAULT now())` keeps only the opaque token subject.
- `DELETE /api/v1/me` runs in one transaction: `pg_advisory_xact_lock(hashtextextended('evora.user_profiles:' || sub, 0))`, delete the profile (cascading to vehicles, journeys, routes, sessions, readings), insert the tombstone (`ON CONFLICT DO NOTHING`).
- Profile creation takes the same lock and inserts only `WHERE NOT EXISTS` a tombstone, so a concurrent request cannot resurrect a deleted profile.

### 10.4 Upgrade path

An existing `V5` database upgrades in place: no table or row is dropped (`CatalogAndUpgradeMigrationIntegrationTest.anExistingV5DatabaseWithDataUpgradesToV7Intact`). `V7` fails rather than duplicating if an operator had already inserted a verified row with the same identity.

---

## 11. Phase 4 Changes (`V8`)

Phase 4 (`V8__offline_sync_cursor_and_idempotency.sql`) implements the durable server-side synchronization substrate (13 tables total in `evora`, adding `UserSyncState` and `SyncChangeLog`).

### 11.1 Monotonic Per-User Cursor (`user_sync_state` + `change_seq`)

- `evora.user_sync_state (user_id UUID PK FK -> user_profiles ON DELETE CASCADE, last_change_seq BIGINT, min_available_change_seq BIGINT, updated_at TIMESTAMPTZ)` holds one counter row per user.
- All 6 user-owned tables (`user_profiles`, `vehicles`, `journeys`, `journey_routes`, `charging_sessions`, `battery_consumption_records`) carry `change_seq BIGINT NOT NULL DEFAULT 1`.
- PostgreSQL `BEFORE INSERT OR UPDATE` triggers call `evora.next_user_change_seq(user_id)` which updates `user_sync_state` with an exclusive row lock held until `COMMIT` or `ROLLBACK`. Concurrent writers for the same user serialize until commit, eliminating out-of-order cursor visibility gaps under `READ COMMITTED`, while distinct users do not block each other (`SyncSequenceConcurrencyIntegrationTest`).
- `AFTER INSERT / UPDATE / DELETE` triggers append ordered events to `evora.sync_change_log (PRIMARY KEY (user_id, change_seq))`, retaining soft-delete tombstones (`deleted = true`) indefinitely in Phase 4. `BEFORE DELETE` on `user_profiles` marks transaction-local `evora.deleting_account_id` so full account erasure via `DELETE /api/v1/me` cascades cleanly leaving zero sync rows.

### 11.2 Client Idempotency Without a Separate Idempotency Table

- `vehicles`, `journeys`, `journey_routes`, and `charging_sessions` gain `create_payload_hash VARCHAR(64)` (`CHECK (create_payload_hash ~ '^[0-9a-f]{64}$')`).
- Normalized canonical JSON SHA-256 hashes enable `200 OK + Idempotent-Replay: true` on identical retries, `409 Conflict` on mismatched payloads or foreign-owned IDs, and `410 Gone` when re-submitting a soft-deleted owner ID.

### 11.3 Pre-Migration Backup & Rollback Strategy (`V7 -> V8`)

- Before applying `V8` to any long-lived database (`evora_dev`), take a custom-format backup with `pg_dump -Fc`.
- `V8` is forward-only and preserves every existing pre-V8 row cleanly (verified by `CatalogAndUpgradeMigrationIntegrationTest.anExistingV5DatabaseWithDataUpgradesToV8Intact` / V7->V8 paths, backfilling `change_seq` and `sync_change_log`).
- Because Flyway migrations are immutable once applied, rolling back a live `V8` migration restores the pre-V8 `pg_dump` snapshot into a clean schema/volume rather than issuing ad-hoc `DROP` DDL.
