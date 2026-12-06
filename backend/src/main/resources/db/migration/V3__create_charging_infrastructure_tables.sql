-- =============================================================================
-- V3: shared charging infrastructure catalog (stations and connectors)
-- Design reference: backend/docs/DATABASE_DESIGN.md sections 5.4-5.5
-- No auth.* dependency.
-- =============================================================================

CREATE TABLE evora.charging_stations (
    id                    uuid          NOT NULL,
    external_source       varchar(40),
    external_station_id   varchar(120),
    name                  varchar(160)  NOT NULL,
    operator_name         varchar(120),
    latitude              numeric(9, 6) NOT NULL,
    longitude             numeric(9, 6) NOT NULL,
    address_line          varchar(255),
    city                  varchar(100),
    state                 varchar(100),
    postal_code           varchar(20),
    country_code          varchar(2)    NOT NULL DEFAULT 'IN',
    access_type           varchar(24)   NOT NULL DEFAULT 'PUBLIC',
    operational_status    varchar(24)   NOT NULL DEFAULT 'UNKNOWN',
    is_24x7               boolean,
    availability_source   varchar(24)   NOT NULL DEFAULT 'ESTIMATED',
    last_status_synced_at timestamptz,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_charging_stations PRIMARY KEY (id),
    CONSTRAINT ck_charging_stations_external_source
        CHECK (external_source IN ('OCPI', 'OPEN_CHARGE_MAP', 'CPO_FEED', 'USER_REPORTED')),
    CONSTRAINT ck_charging_stations_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_charging_stations_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_charging_stations_country_code CHECK (country_code ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_charging_stations_access_type
        CHECK (access_type IN ('PUBLIC', 'SEMI_PUBLIC', 'PRIVATE', 'RESTRICTED')),
    CONSTRAINT ck_charging_stations_operational_status
        CHECK (operational_status IN ('OPERATIONAL', 'MAINTENANCE', 'OFFLINE', 'PLANNED', 'UNKNOWN')),
    CONSTRAINT ck_charging_stations_availability_source
        CHECK (availability_source IN ('LIVE_TELEMETRY', 'CACHED_FEED', 'COMMUNITY_REPORTED', 'ESTIMATED'))
);

COMMENT ON TABLE evora.charging_stations IS 'Shared charging station catalog cached for offline-first routing.';

CREATE UNIQUE INDEX uq_charging_stations_external
    ON evora.charging_stations (external_source, external_station_id)
    WHERE external_source IS NOT NULL AND external_station_id IS NOT NULL;

CREATE INDEX idx_charging_stations_geo
    ON evora.charging_stations (latitude, longitude);

CREATE INDEX idx_charging_stations_region_status
    ON evora.charging_stations (state, city, operational_status);

CREATE TABLE evora.charging_connectors (
    id                    uuid          NOT NULL,
    station_id            uuid          NOT NULL,
    connector_code        varchar(40)   NOT NULL,
    connector_type        varchar(32)   NOT NULL,
    power_type            varchar(16)   NOT NULL,
    max_power_kw          numeric(7, 2) NOT NULL,
    max_voltage_v         numeric(6, 2),
    max_amperage_a        numeric(6, 2),
    tariff_per_kwh_inr    numeric(8, 2),
    availability_status   varchar(24)   NOT NULL DEFAULT 'UNKNOWN',
    status_source         varchar(24)   NOT NULL DEFAULT 'ESTIMATED',
    last_status_synced_at timestamptz,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_charging_connectors PRIMARY KEY (id),
    CONSTRAINT uq_charging_connectors_station_code UNIQUE (station_id, connector_code),
    CONSTRAINT uq_charging_connectors_station_id UNIQUE (station_id, id),
    CONSTRAINT fk_charging_connectors_station FOREIGN KEY (station_id)
        REFERENCES evora.charging_stations (id) ON DELETE CASCADE,
    CONSTRAINT ck_charging_connectors_connector_type CHECK (connector_type IN
        ('TYPE_2', 'CCS2', 'CHADEMO', 'GB_T', 'BHARAT_AC_001', 'BHARAT_DC_001', 'IS_17017_2_6', 'PROPRIETARY_2W')),
    CONSTRAINT ck_charging_connectors_power_type CHECK (power_type IN ('AC_1_PHASE', 'AC_3_PHASE', 'DC')),
    CONSTRAINT ck_charging_connectors_max_power CHECK (max_power_kw > 0),
    CONSTRAINT ck_charging_connectors_max_voltage CHECK (max_voltage_v > 0),
    CONSTRAINT ck_charging_connectors_max_amperage CHECK (max_amperage_a > 0),
    CONSTRAINT ck_charging_connectors_tariff CHECK (tariff_per_kwh_inr >= 0),
    CONSTRAINT ck_charging_connectors_availability_status
        CHECK (availability_status IN ('AVAILABLE', 'OCCUPIED', 'OUT_OF_ORDER', 'RESERVED', 'UNKNOWN')),
    CONSTRAINT ck_charging_connectors_status_source
        CHECK (status_source IN ('LIVE_TELEMETRY', 'CACHED_FEED', 'COMMUNITY_REPORTED', 'ESTIMATED'))
);

COMMENT ON TABLE evora.charging_connectors IS 'EVSE/connector definitions belonging to a charging station.';

CREATE INDEX idx_charging_connectors_type_power
    ON evora.charging_connectors (connector_type, max_power_kw, availability_status);
