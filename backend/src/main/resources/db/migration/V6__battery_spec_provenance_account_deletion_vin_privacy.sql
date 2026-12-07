-- =============================================================================
-- V6: battery-spec catalogue provenance, account-deletion tombstones, VIN privacy
--
-- Schema only. The Tata Motors / Mahindra catalogue rows are data and live in V7.
-- Approved design: docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md section 4 (decision D1)
-- and docs/ACCOUNT_DELETION.md (decision D2).
--
-- Every change is additive or relaxes a constraint, so rows written under V1-V5 stay valid.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. vehicle_battery_specs: "unavailable" must be representable, and every catalogue
--    row is identified by generation and drive layout as well as model.
-- -----------------------------------------------------------------------------

-- No manufacturer publishes usable capacity. Baseline efficiency would have to be
-- derived (= invented), and the charging connector is not stated in every official source.
ALTER TABLE evora.vehicle_battery_specs
    ALTER COLUMN usable_capacity_kwh DROP NOT NULL,
    ALTER COLUMN baseline_efficiency_wh_per_km DROP NOT NULL,
    ALTER COLUMN primary_connector_type DROP NOT NULL;

ALTER TABLE evora.vehicle_battery_specs
    ADD COLUMN generation       varchar(80),
    ADD COLUMN drive_layout     varchar(10),
    ADD COLUMN range_test_cycle varchar(80),
    ADD COLUMN launched_on      date,
    ADD COLUMN variant_names    varchar(300);

ALTER TABLE evora.vehicle_battery_specs
    ADD CONSTRAINT ck_vehicle_battery_specs_drive_layout CHECK (drive_layout IN ('FWD', 'RWD', 'AWD')),
    ADD CONSTRAINT ck_vehicle_battery_specs_launched_on CHECK (launched_on >= DATE '2000-01-01'),
    -- A certified range without its test cycle cannot be compared, so verified rows need both.
    ADD CONSTRAINT ck_vehicle_battery_specs_range_cycle
        CHECK (NOT is_verified_catalog OR rated_range_km IS NULL OR range_test_cycle IS NOT NULL);

COMMENT ON COLUMN evora.vehicle_battery_specs.nominal_capacity_kwh IS
    'Battery capacity as stated by the manufacturer (gross/nominal). Never a usable figure unless stated.';
COMMENT ON COLUMN evora.vehicle_battery_specs.usable_capacity_kwh IS
    'Usable capacity only where the manufacturer publishes it; NULL = not published.';
COMMENT ON COLUMN evora.vehicle_battery_specs.generation IS
    'Manufacturer generation/launch label, e.g. "All-new Nexon.ev (2023)". Part of the catalogue identity.';
COMMENT ON COLUMN evora.vehicle_battery_specs.range_test_cycle IS
    'Test cycle exactly as published for rated_range_km, e.g. "MIDC P1+P2", "ARAI certified (cycle not stated)".';
COMMENT ON COLUMN evora.vehicle_battery_specs.variant_names IS
    'Manufacturer variant/persona names that use this battery pack, as published.';

-- Duplicate rule for verified catalogue rows: make + model + generation + drive layout + capacity
-- (model_year kept so existing verified rows keyed by year stay distinct). The free-text variant
-- label is deliberately not part of the key: two spellings of one pack must still collide.
DROP INDEX evora.uq_vehicle_battery_specs_catalog;

CREATE UNIQUE INDEX uq_vehicle_battery_specs_catalog
    ON evora.vehicle_battery_specs (
        lower(make), lower(model), lower(coalesce(generation, '')), coalesce(drive_layout, ''),
        nominal_capacity_kwh, coalesce(model_year, 0))
    WHERE is_verified_catalog = true;

-- -----------------------------------------------------------------------------
-- 2. Provenance: where each catalogue value comes from.
-- -----------------------------------------------------------------------------
CREATE TABLE evora.vehicle_battery_spec_sources (
    id              uuid          NOT NULL,
    battery_spec_id uuid          NOT NULL,
    source_url      varchar(1000) NOT NULL,
    source_title    varchar(300)  NOT NULL,
    publisher       varchar(120)  NOT NULL,
    published_on    date,
    verified_on     date          NOT NULL,
    fields_covered  varchar(300)  NOT NULL,
    evidence_note   text,
    created_at      timestamptz   NOT NULL DEFAULT now(),
    updated_at      timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_vehicle_battery_spec_sources PRIMARY KEY (id),
    CONSTRAINT fk_vehicle_battery_spec_sources_spec FOREIGN KEY (battery_spec_id)
        REFERENCES evora.vehicle_battery_specs (id) ON DELETE CASCADE,
    CONSTRAINT uq_vehicle_battery_spec_sources_spec_url UNIQUE (battery_spec_id, source_url),
    CONSTRAINT ck_vehicle_battery_spec_sources_url CHECK (source_url ~ '^https://[^\s]+$'),
    CONSTRAINT ck_vehicle_battery_spec_sources_title CHECK (btrim(source_title) <> ''),
    CONSTRAINT ck_vehicle_battery_spec_sources_publisher CHECK (btrim(publisher) <> ''),
    CONSTRAINT ck_vehicle_battery_spec_sources_fields CHECK (btrim(fields_covered) <> ''),
    CONSTRAINT ck_vehicle_battery_spec_sources_dates
        CHECK (published_on IS NULL OR published_on <= verified_on)
);

COMMENT ON TABLE evora.vehicle_battery_spec_sources IS
    'Manufacturer source for catalogue values: URL, title, publisher, verification date, fields it supports.';

-- -----------------------------------------------------------------------------
-- 3. Account deletion (DELETE /api/v1/me).
--    Deleting user_profiles cascades to every user-owned table (V2, V4, V5). The tombstone keeps
--    only the opaque identity-provider subject so that an access token issued before the deletion
--    (valid for up to 5 minutes) cannot recreate the profile or reach any data.
-- -----------------------------------------------------------------------------
CREATE TABLE evora.deleted_accounts (
    subject_id uuid        NOT NULL,
    deleted_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_deleted_accounts PRIMARY KEY (subject_id)
);

COMMENT ON TABLE evora.deleted_accounts IS
    'Identity-provider subjects (JWT sub) whose EVORA data was erased. No other personal data is kept.';

-- -----------------------------------------------------------------------------
-- 4. VIN privacy: the V2 index made VINs unique across all users, so a 409 on create/update
--    revealed that another account had registered that VIN. Uniqueness is now per user.
-- -----------------------------------------------------------------------------
DROP INDEX evora.uq_vehicles_vin;

CREATE UNIQUE INDEX uq_vehicles_user_vin
    ON evora.vehicles (user_id, vin) WHERE vin IS NOT NULL AND deleted_at IS NULL;
