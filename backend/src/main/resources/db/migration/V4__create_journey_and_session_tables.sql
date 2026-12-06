-- =============================================================================
-- V4: journeys, journey routes, charging sessions
-- Design reference: backend/docs/DATABASE_DESIGN.md sections 5.6-5.8 and risk 7.2
--
-- Ownership integrity: composite FKs (user_id, vehicle_id) and (user_id, journey_id)
-- guarantee a row can only reference a vehicle/journey of the SAME user.
-- Optional composite FKs use PostgreSQL 15+ column-list actions
-- (ON DELETE SET NULL (journey_id)) so user_id (NOT NULL) is never nulled.
-- =============================================================================

CREATE TABLE evora.journeys (
    id                     uuid          NOT NULL,
    user_id                uuid          NOT NULL,
    vehicle_id             uuid          NOT NULL,
    title                  varchar(160),
    origin_name            varchar(180)  NOT NULL,
    origin_latitude        numeric(9, 6) NOT NULL,
    origin_longitude       numeric(9, 6) NOT NULL,
    destination_name       varchar(180)  NOT NULL,
    destination_latitude   numeric(9, 6) NOT NULL,
    destination_longitude  numeric(9, 6) NOT NULL,
    initial_soc_pct        numeric(5, 2) NOT NULL,
    initial_soc_source     varchar(24)   NOT NULL,
    target_arrival_soc_pct numeric(5, 2) NOT NULL,
    planned_departure_at   timestamptz,
    actual_started_at      timestamptz,
    actual_completed_at    timestamptz,
    journey_status         varchar(24)   NOT NULL DEFAULT 'PLANNED',
    offline_created        boolean       NOT NULL DEFAULT false,
    sync_version           bigint        NOT NULL DEFAULT 1,
    client_updated_at      timestamptz,
    deleted_at             timestamptz,
    created_at             timestamptz   NOT NULL DEFAULT now(),
    updated_at             timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_journeys PRIMARY KEY (id),
    CONSTRAINT uq_journeys_user_id_id UNIQUE (user_id, id),
    CONSTRAINT fk_journeys_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT fk_journeys_user_vehicle FOREIGN KEY (user_id, vehicle_id)
        REFERENCES evora.vehicles (user_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_journeys_origin_latitude CHECK (origin_latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_journeys_origin_longitude CHECK (origin_longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_journeys_destination_latitude CHECK (destination_latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_journeys_destination_longitude CHECK (destination_longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_journeys_initial_soc CHECK (initial_soc_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_journeys_initial_soc_source
        CHECK (initial_soc_source IN ('TELEMETRY_OBD', 'TELEMETRY_OEM', 'ESTIMATED', 'MANUAL')),
    CONSTRAINT ck_journeys_target_arrival_soc CHECK (target_arrival_soc_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_journeys_completion_order
        CHECK (actual_completed_at IS NULL OR actual_started_at IS NULL OR actual_completed_at >= actual_started_at),
    CONSTRAINT ck_journeys_status CHECK (journey_status IN
        ('PLANNED', 'ACTIVE', 'PAUSED', 'COMPLETED', 'CANCELLED', 'RECOVERED_OFFLINE')),
    CONSTRAINT ck_journeys_sync_version CHECK (sync_version >= 1)
);

COMMENT ON TABLE evora.journeys IS 'User-planned or offline-initiated EV trip tied to one owned vehicle.';

CREATE INDEX idx_journeys_user_status_updated
    ON evora.journeys (user_id, journey_status, updated_at DESC) WHERE deleted_at IS NULL;

CREATE INDEX idx_journeys_vehicle
    ON evora.journeys (vehicle_id) WHERE deleted_at IS NULL;

CREATE TABLE evora.journey_routes (
    id                         uuid           NOT NULL,
    journey_id                 uuid           NOT NULL,
    route_version              integer        NOT NULL DEFAULT 1,
    route_source               varchar(24)    NOT NULL,
    total_distance_km          numeric(10, 3) NOT NULL,
    estimated_duration_minutes integer        NOT NULL,
    estimated_energy_kwh       numeric(8, 3)  NOT NULL,
    estimated_arrival_soc_pct  numeric(5, 2)  NOT NULL,
    predicted_charging_stops   integer        NOT NULL DEFAULT 0,
    encoded_polyline           text,
    waypoints_summary_json     jsonb,
    confidence_level           varchar(16)    NOT NULL DEFAULT 'MEDIUM',
    is_selected                boolean        NOT NULL DEFAULT false,
    sync_version               bigint         NOT NULL DEFAULT 1,
    client_updated_at          timestamptz,
    deleted_at                 timestamptz,
    created_at                 timestamptz    NOT NULL DEFAULT now(),
    updated_at                 timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT pk_journey_routes PRIMARY KEY (id),
    CONSTRAINT uq_journey_routes_journey_version UNIQUE (journey_id, route_version),
    CONSTRAINT uq_journey_routes_journey_id_id UNIQUE (journey_id, id),
    CONSTRAINT fk_journey_routes_journey FOREIGN KEY (journey_id)
        REFERENCES evora.journeys (id) ON DELETE CASCADE,
    CONSTRAINT ck_journey_routes_version CHECK (route_version >= 1),
    CONSTRAINT ck_journey_routes_source
        CHECK (route_source IN ('ONLINE_PLANNER', 'OFFLINE_CACHE', 'AGENTIC_REROUTE', 'MANUAL')),
    CONSTRAINT ck_journey_routes_distance CHECK (total_distance_km >= 0),
    CONSTRAINT ck_journey_routes_duration CHECK (estimated_duration_minutes >= 0),
    CONSTRAINT ck_journey_routes_energy CHECK (estimated_energy_kwh >= 0),
    CONSTRAINT ck_journey_routes_arrival_soc CHECK (estimated_arrival_soc_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_journey_routes_charging_stops CHECK (predicted_charging_stops >= 0),
    CONSTRAINT ck_journey_routes_confidence CHECK (confidence_level IN ('HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_journey_routes_sync_version CHECK (sync_version >= 1)
);

COMMENT ON TABLE evora.journey_routes IS 'Candidate, selected or offline-recalculated route snapshots for a journey.';

CREATE UNIQUE INDEX uq_journey_routes_selected
    ON evora.journey_routes (journey_id) WHERE is_selected = true AND deleted_at IS NULL;

CREATE TABLE evora.charging_sessions (
    id                   uuid           NOT NULL,
    user_id              uuid           NOT NULL,
    vehicle_id           uuid           NOT NULL,
    journey_id           uuid,
    station_id           uuid,
    connector_id         uuid,
    ad_hoc_location_name varchar(160),
    session_status       varchar(24)    NOT NULL DEFAULT 'PLANNED',
    data_source          varchar(24)    NOT NULL,
    started_at           timestamptz,
    ended_at             timestamptz,
    start_soc_pct        numeric(5, 2),
    end_soc_pct          numeric(5, 2),
    energy_delivered_kwh numeric(8, 3),
    peak_power_kw        numeric(7, 2),
    total_cost_inr       numeric(10, 2),
    sync_version         bigint         NOT NULL DEFAULT 1,
    client_updated_at    timestamptz,
    deleted_at           timestamptz,
    created_at           timestamptz    NOT NULL DEFAULT now(),
    updated_at           timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT pk_charging_sessions PRIMARY KEY (id),
    CONSTRAINT fk_charging_sessions_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT fk_charging_sessions_user_vehicle FOREIGN KEY (user_id, vehicle_id)
        REFERENCES evora.vehicles (user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_charging_sessions_user_journey FOREIGN KEY (user_id, journey_id)
        REFERENCES evora.journeys (user_id, id) ON DELETE SET NULL (journey_id),
    CONSTRAINT fk_charging_sessions_station FOREIGN KEY (station_id)
        REFERENCES evora.charging_stations (id) ON DELETE SET NULL,
    CONSTRAINT fk_charging_sessions_station_connector FOREIGN KEY (station_id, connector_id)
        REFERENCES evora.charging_connectors (station_id, id) ON DELETE SET NULL (connector_id),
    -- Single-column FK carries the delete action independently of station_id: when a station
    -- is deleted, station_id may already be NULL when the cascaded connector delete runs, and
    -- the composite (MATCH SIMPLE) action would no longer match the row.
    CONSTRAINT fk_charging_sessions_connector FOREIGN KEY (connector_id)
        REFERENCES evora.charging_connectors (id) ON DELETE SET NULL,
    CONSTRAINT ck_charging_sessions_status
        CHECK (session_status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'ABORTED', 'FAILED')),
    CONSTRAINT ck_charging_sessions_data_source
        CHECK (data_source IN ('TELEMETRY', 'CPO_RECEIPT', 'ESTIMATED', 'MANUAL')),
    CONSTRAINT ck_charging_sessions_time_order
        CHECK (ended_at IS NULL OR started_at IS NULL OR ended_at >= started_at),
    CONSTRAINT ck_charging_sessions_start_soc CHECK (start_soc_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_charging_sessions_end_soc CHECK (end_soc_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_charging_sessions_energy CHECK (energy_delivered_kwh >= 0),
    CONSTRAINT ck_charging_sessions_peak_power CHECK (peak_power_kw >= 0),
    CONSTRAINT ck_charging_sessions_cost CHECK (total_cost_inr >= 0),
    CONSTRAINT ck_charging_sessions_sync_version CHECK (sync_version >= 1)
);

COMMENT ON TABLE evora.charging_sessions IS
    'Charging events for an owned vehicle, optionally linked to an owned journey, station and connector.';

CREATE INDEX idx_charging_sessions_user_started
    ON evora.charging_sessions (user_id, started_at DESC) WHERE deleted_at IS NULL;

CREATE INDEX idx_charging_sessions_vehicle_started
    ON evora.charging_sessions (vehicle_id, started_at DESC) WHERE deleted_at IS NULL;

CREATE INDEX idx_charging_sessions_journey
    ON evora.charging_sessions (journey_id) WHERE journey_id IS NOT NULL AND deleted_at IS NULL;

CREATE INDEX idx_charging_sessions_station
    ON evora.charging_sessions (station_id) WHERE station_id IS NOT NULL;

-- Supports ON DELETE of a connector (both connector FK lookups)
CREATE INDEX idx_charging_sessions_connector
    ON evora.charging_sessions (connector_id) WHERE connector_id IS NOT NULL;

-- -----------------------------------------------------------------------------
-- Invariant: connector_id requires station_id (design 5.8).
-- Implemented as a DEFERRED constraint trigger, not a CHECK: deleting a station
-- cascades to its connectors, and PostgreSQL queues the cascaded
-- SET NULL (connector_id) on sessions AFTER the station FK's SET NULL (station_id).
-- An immediate CHECK would see (station NULL, connector set) mid-statement and
-- abort the delete. The trigger re-reads the row's final state at commit
-- (verified by ReferentialIntegrityIntegrationTest).
-- Without the invariant, MATCH SIMPLE would skip the composite FK whenever
-- station_id is NULL, leaving connector_id unverified.
-- -----------------------------------------------------------------------------
CREATE FUNCTION evora.ck_charging_sessions_connector_requires_station()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM evora.charging_sessions s
               WHERE s.id = NEW.id AND s.connector_id IS NOT NULL AND s.station_id IS NULL) THEN
        RAISE EXCEPTION 'charging_sessions.connector_id requires station_id (id %)', NEW.id
            USING ERRCODE = 'check_violation', CONSTRAINT = 'ck_charging_sessions_connector_requires_station',
                  SCHEMA = 'evora', TABLE = 'charging_sessions';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER ck_charging_sessions_connector_requires_station
    AFTER INSERT OR UPDATE OF station_id, connector_id ON evora.charging_sessions
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION evora.ck_charging_sessions_connector_requires_station();
