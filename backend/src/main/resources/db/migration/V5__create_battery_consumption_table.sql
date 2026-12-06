-- =============================================================================
-- V5: battery consumption / state-of-charge time series
-- Design reference: backend/docs/DATABASE_DESIGN.md section 5.9
-- Carries user_id directly (composite-FK enforced) so ownership checks and
-- time-series queries never need to join vehicles.
-- =============================================================================

CREATE TABLE evora.battery_consumption_records (
    id                           uuid           NOT NULL,
    user_id                      uuid           NOT NULL,
    vehicle_id                   uuid           NOT NULL,
    journey_id                   uuid,
    journey_route_id             uuid,
    recorded_at                  timestamptz    NOT NULL,
    data_source                  varchar(24)    NOT NULL,
    soc_pct                      numeric(5, 2)  NOT NULL,
    soh_pct                      numeric(5, 2),
    estimated_remaining_range_km numeric(10, 3),
    odometer_km                  numeric(10, 3),
    distance_delta_km            numeric(10, 3),
    energy_consumed_kwh          numeric(8, 3),
    avg_consumption_wh_per_km    numeric(8, 3),
    battery_temp_celsius         numeric(5, 2),
    ambient_temp_celsius         numeric(5, 2),
    latitude                     numeric(9, 6),
    longitude                    numeric(9, 6),
    sync_version                 bigint         NOT NULL DEFAULT 1,
    client_updated_at            timestamptz,
    created_at                   timestamptz    NOT NULL DEFAULT now(),
    updated_at                   timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT pk_battery_consumption_records PRIMARY KEY (id),
    CONSTRAINT fk_battery_consumption_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT fk_battery_consumption_user_vehicle FOREIGN KEY (user_id, vehicle_id)
        REFERENCES evora.vehicles (user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_battery_consumption_user_journey FOREIGN KEY (user_id, journey_id)
        REFERENCES evora.journeys (user_id, id) ON DELETE SET NULL (journey_id),
    CONSTRAINT fk_battery_consumption_journey_route FOREIGN KEY (journey_id, journey_route_id)
        REFERENCES evora.journey_routes (journey_id, id) ON DELETE SET NULL (journey_route_id),
    -- Single-column FK carries the delete action independently of journey_id (see V4,
    -- fk_charging_sessions_connector): when a journey is deleted, journey_id may already be
    -- NULL when the cascaded route delete runs.
    CONSTRAINT fk_battery_consumption_route FOREIGN KEY (journey_route_id)
        REFERENCES evora.journey_routes (id) ON DELETE SET NULL,
    CONSTRAINT ck_battery_consumption_data_source
        CHECK (data_source IN ('TELEMETRY_OBD', 'TELEMETRY_OEM', 'ESTIMATED', 'MANUAL')),
    CONSTRAINT ck_battery_consumption_soc CHECK (soc_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_battery_consumption_soh CHECK (soh_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_battery_consumption_remaining_range CHECK (estimated_remaining_range_km >= 0),
    CONSTRAINT ck_battery_consumption_odometer CHECK (odometer_km >= 0),
    CONSTRAINT ck_battery_consumption_distance_delta CHECK (distance_delta_km >= 0),
    CONSTRAINT ck_battery_consumption_energy CHECK (energy_consumed_kwh >= 0),
    CONSTRAINT ck_battery_consumption_avg CHECK (avg_consumption_wh_per_km >= 0),
    CONSTRAINT ck_battery_consumption_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_battery_consumption_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_battery_consumption_sync_version CHECK (sync_version >= 1)
);

COMMENT ON TABLE evora.battery_consumption_records IS
    'Time-ordered SoC/consumption observations and estimates. Partition by recorded_at if volume requires.';

CREATE INDEX idx_battery_consumption_vehicle_recorded
    ON evora.battery_consumption_records (vehicle_id, recorded_at DESC);

CREATE INDEX idx_battery_consumption_user_recorded
    ON evora.battery_consumption_records (user_id, recorded_at DESC);

CREATE INDEX idx_battery_consumption_journey_recorded
    ON evora.battery_consumption_records (journey_id, recorded_at ASC) WHERE journey_id IS NOT NULL;

CREATE INDEX idx_battery_consumption_vehicle_source
    ON evora.battery_consumption_records (vehicle_id, data_source, recorded_at DESC);

-- Supports ON DELETE of a journey route (both route FK lookups)
CREATE INDEX idx_battery_consumption_journey_route
    ON evora.battery_consumption_records (journey_route_id) WHERE journey_route_id IS NOT NULL;

-- -----------------------------------------------------------------------------
-- Invariant: journey_route_id requires journey_id (design 5.9). SECURITY-RELEVANT:
-- with journey_id NULL, MATCH SIMPLE skips fk_battery_consumption_journey_route,
-- so a reading could otherwise point at a route of ANOTHER user's journey.
-- DEFERRED constraint trigger instead of CHECK for the same reason as V4:
-- deleting a journey cascades to its routes, and the cascaded
-- SET NULL (journey_route_id) is queued after SET NULL (journey_id).
-- -----------------------------------------------------------------------------
CREATE FUNCTION evora.ck_battery_consumption_route_requires_journey()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM evora.battery_consumption_records b
               WHERE b.id = NEW.id AND b.journey_route_id IS NOT NULL AND b.journey_id IS NULL) THEN
        RAISE EXCEPTION 'battery_consumption_records.journey_route_id requires journey_id (id %)', NEW.id
            USING ERRCODE = 'check_violation', CONSTRAINT = 'ck_battery_consumption_route_requires_journey',
                  SCHEMA = 'evora', TABLE = 'battery_consumption_records';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER ck_battery_consumption_route_requires_journey
    AFTER INSERT OR UPDATE OF journey_id, journey_route_id ON evora.battery_consumption_records
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION evora.ck_battery_consumption_route_requires_journey();
