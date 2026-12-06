-- =============================================================================
-- V2: user profiles, vehicle battery specification catalog, vehicles
-- Design reference: backend/docs/DATABASE_DESIGN.md sections 5.1-5.3
--
-- IMPORTANT: user_profiles.id -> auth.users(id) is deliberately NOT created here.
-- In Supabase, evora_migrator cannot hold REFERENCES on auth.users (postgres
-- holds it without GRANT OPTION and the owner is a reserved Supabase role).
-- The constraint fk_user_profiles_auth_user is attached right after this
-- migration by a separate privileged step:
--   cloud : backend/docs/database/security/cloud/p001_user_profiles_auth_fk.sql
--   local : backend/docs/database/security/local/privileged/p001-local-user-profiles-auth-fk.sql
-- This keeps every Flyway migration identical between local Docker and Supabase.
-- =============================================================================

CREATE TABLE evora.user_profiles (
    id                      uuid         NOT NULL,
    display_name            varchar(120) NOT NULL,
    preferred_distance_unit varchar(10)  NOT NULL DEFAULT 'KM',
    preferred_currency      varchar(3)   NOT NULL DEFAULT 'INR',
    timezone                varchar(64)  NOT NULL DEFAULT 'Asia/Kolkata',
    sync_version            bigint       NOT NULL DEFAULT 1,
    client_updated_at       timestamptz,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_profiles PRIMARY KEY (id),
    CONSTRAINT ck_user_profiles_distance_unit CHECK (preferred_distance_unit IN ('KM', 'MI')),
    CONSTRAINT ck_user_profiles_currency CHECK (preferred_currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_user_profiles_sync_version CHECK (sync_version >= 1)
);

COMMENT ON TABLE evora.user_profiles IS
    'EVORA profile keyed by Supabase auth.users.id (FK fk_user_profiles_auth_user attached by privileged step P001).';

CREATE TABLE evora.vehicle_battery_specs (
    id                            uuid          NOT NULL,
    make                          varchar(80)   NOT NULL,
    model                         varchar(100)  NOT NULL,
    variant                       varchar(100),
    model_year                    smallint,
    vehicle_category              varchar(20)   NOT NULL,
    nominal_capacity_kwh          numeric(8, 3) NOT NULL,
    usable_capacity_kwh           numeric(8, 3) NOT NULL,
    rated_range_km                numeric(10, 3),
    baseline_efficiency_wh_per_km numeric(8, 3) NOT NULL,
    max_ac_charge_kw              numeric(7, 2),
    max_dc_charge_kw              numeric(7, 2),
    primary_connector_type        varchar(32)   NOT NULL,
    secondary_connector_type      varchar(32),
    battery_chemistry             varchar(32),
    nominal_voltage_v             numeric(6, 2),
    is_verified_catalog           boolean       NOT NULL DEFAULT false,
    created_at                    timestamptz   NOT NULL DEFAULT now(),
    updated_at                    timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_vehicle_battery_specs PRIMARY KEY (id),
    CONSTRAINT ck_vehicle_battery_specs_model_year CHECK (model_year BETWEEN 2010 AND 2100),
    CONSTRAINT ck_vehicle_battery_specs_category
        CHECK (vehicle_category IN ('TWO_WHEELER', 'THREE_WHEELER', 'FOUR_WHEELER', 'COMMERCIAL')),
    CONSTRAINT ck_vehicle_battery_specs_nominal_capacity CHECK (nominal_capacity_kwh > 0),
    CONSTRAINT ck_vehicle_battery_specs_usable_capacity
        CHECK (usable_capacity_kwh > 0 AND usable_capacity_kwh <= nominal_capacity_kwh),
    CONSTRAINT ck_vehicle_battery_specs_rated_range CHECK (rated_range_km > 0),
    CONSTRAINT ck_vehicle_battery_specs_efficiency CHECK (baseline_efficiency_wh_per_km > 0),
    CONSTRAINT ck_vehicle_battery_specs_max_ac CHECK (max_ac_charge_kw >= 0),
    CONSTRAINT ck_vehicle_battery_specs_max_dc CHECK (max_dc_charge_kw >= 0),
    CONSTRAINT ck_vehicle_battery_specs_primary_connector CHECK (primary_connector_type IN
        ('TYPE_2', 'CCS2', 'CHADEMO', 'GB_T', 'BHARAT_AC_001', 'BHARAT_DC_001', 'IS_17017_2_6', 'PROPRIETARY_2W')),
    CONSTRAINT ck_vehicle_battery_specs_secondary_connector CHECK (secondary_connector_type IN
        ('TYPE_2', 'CCS2', 'CHADEMO', 'GB_T', 'BHARAT_AC_001', 'BHARAT_DC_001', 'IS_17017_2_6', 'PROPRIETARY_2W')),
    CONSTRAINT ck_vehicle_battery_specs_chemistry
        CHECK (battery_chemistry IN ('LFP', 'NMC', 'NCA', 'LTO', 'OTHER')),
    CONSTRAINT ck_vehicle_battery_specs_voltage CHECK (nominal_voltage_v > 0)
);

COMMENT ON TABLE evora.vehicle_battery_specs IS
    'Shared static EV battery/charging specification catalog. No user-specific or live battery state.';

CREATE UNIQUE INDEX uq_vehicle_battery_specs_catalog
    ON evora.vehicle_battery_specs (lower(make), lower(model), lower(coalesce(variant, '')), coalesce(model_year, 0))
    WHERE is_verified_catalog = true;

CREATE INDEX idx_vehicle_battery_specs_category_make
    ON evora.vehicle_battery_specs (vehicle_category, make, model);

CREATE TABLE evora.vehicles (
    id                    uuid         NOT NULL,
    user_id               uuid         NOT NULL,
    battery_spec_id       uuid         NOT NULL,
    nickname              varchar(80)  NOT NULL,
    registration_number   varchar(20),
    vin                   varchar(32),
    telemetry_capability  varchar(24)  NOT NULL DEFAULT 'NONE',
    telemetry_provider    varchar(60),
    min_reserve_soc_pct   numeric(5, 2) NOT NULL DEFAULT 15.00,
    target_charge_soc_pct numeric(5, 2) NOT NULL DEFAULT 80.00,
    is_default            boolean      NOT NULL DEFAULT false,
    vehicle_status        varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    sync_version          bigint       NOT NULL DEFAULT 1,
    client_updated_at     timestamptz,
    deleted_at            timestamptz,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_vehicles PRIMARY KEY (id),
    CONSTRAINT uq_vehicles_user_id_id UNIQUE (user_id, id),
    CONSTRAINT fk_vehicles_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT fk_vehicles_battery_spec FOREIGN KEY (battery_spec_id)
        REFERENCES evora.vehicle_battery_specs (id) ON DELETE RESTRICT,
    CONSTRAINT ck_vehicles_telemetry_capability
        CHECK (telemetry_capability IN ('NONE', 'OBD_BLE', 'OEM_CLOUD_API', 'HYBRID')),
    CONSTRAINT ck_vehicles_telemetry_provider
        CHECK (telemetry_capability <> 'NONE' OR telemetry_provider IS NULL),
    CONSTRAINT ck_vehicles_min_reserve_soc CHECK (min_reserve_soc_pct BETWEEN 0 AND 50),
    CONSTRAINT ck_vehicles_target_charge_soc CHECK (target_charge_soc_pct BETWEEN 50 AND 100),
    CONSTRAINT ck_vehicles_status CHECK (vehicle_status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT ck_vehicles_sync_version CHECK (sync_version >= 1)
);

COMMENT ON TABLE evora.vehicles IS 'User-owned EV. Live SoC lives in battery_consumption_records.';

CREATE UNIQUE INDEX uq_vehicles_vin
    ON evora.vehicles (vin) WHERE vin IS NOT NULL AND deleted_at IS NULL;

CREATE UNIQUE INDEX uq_vehicles_user_default
    ON evora.vehicles (user_id) WHERE is_default = true AND deleted_at IS NULL;

CREATE INDEX idx_vehicles_user_status
    ON evora.vehicles (user_id, vehicle_status) WHERE deleted_at IS NULL;

CREATE INDEX idx_vehicles_battery_spec
    ON evora.vehicles (battery_spec_id);
