-- =============================================================================
-- V8: Durable per-user sync cursor (user_sync_state + sync_change_log),
--     monotonic change_seq across all 6 user-owned tables, trigger serialization
--     held until commit, and idempotency payload hash columns.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Per-user locked sync sequence counter & durable append-only change feed.
-- -----------------------------------------------------------------------------
CREATE TABLE evora.user_sync_state (
    user_id                  uuid        NOT NULL,
    last_change_seq          bigint      NOT NULL DEFAULT 0,
    min_available_change_seq bigint      NOT NULL DEFAULT 1,
    updated_at               timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_sync_state PRIMARY KEY (user_id),
    CONSTRAINT fk_user_sync_state_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_sync_state_last_seq CHECK (last_change_seq >= 0),
    CONSTRAINT ck_user_sync_state_min_seq CHECK (min_available_change_seq >= 1)
);

COMMENT ON TABLE evora.user_sync_state IS
    'Per-user monotonic sync counter row; updates acquire an exclusive row lock held until commit.';

CREATE TABLE evora.sync_change_log (
    user_id      uuid        NOT NULL,
    change_seq   bigint      NOT NULL,
    entity_type  varchar(32) NOT NULL,
    entity_id    uuid        NOT NULL,
    parent_id    uuid,
    operation    varchar(16) NOT NULL,
    sync_version bigint      NOT NULL DEFAULT 1,
    deleted      boolean     NOT NULL DEFAULT false,
    deleted_at   timestamptz,
    occurred_at  timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_sync_change_log PRIMARY KEY (user_id, change_seq),
    CONSTRAINT fk_sync_change_log_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT ck_sync_change_log_seq CHECK (change_seq >= 1),
    CONSTRAINT ck_sync_change_log_entity_type CHECK (entity_type IN (
        'USER_PROFILE', 'VEHICLE', 'JOURNEY', 'JOURNEY_ROUTE', 'CHARGING_SESSION', 'BATTERY_RECORD')),
    CONSTRAINT ck_sync_change_log_operation CHECK (operation IN ('UPSERT', 'DELETE')),
    CONSTRAINT ck_sync_change_log_sync_version CHECK (sync_version >= 1)
);

CREATE INDEX idx_sync_change_log_user_entity
    ON evora.sync_change_log (user_id, entity_type, entity_id, change_seq DESC);

COMMENT ON TABLE evora.sync_change_log IS
    'Append-only per-user sync feed retaining durable delete tombstones across incremental pulls.';

-- -----------------------------------------------------------------------------
-- 2. Add change_seq across all 6 user-owned tables + create_payload_hash on
--    client-idempotent resources (vehicles, journeys, journey_routes, charging_sessions).
-- -----------------------------------------------------------------------------
ALTER TABLE evora.user_profiles
    ADD COLUMN change_seq bigint NOT NULL DEFAULT 1,
    ADD CONSTRAINT ck_user_profiles_change_seq CHECK (change_seq >= 1);

ALTER TABLE evora.vehicles
    ADD COLUMN change_seq          bigint      NOT NULL DEFAULT 1,
    ADD COLUMN create_payload_hash varchar(64),
    ADD CONSTRAINT ck_vehicles_change_seq CHECK (change_seq >= 1),
    ADD CONSTRAINT ck_vehicles_create_payload_hash
        CHECK (create_payload_hash IS NULL OR create_payload_hash ~ '^[0-9a-f]{64}$');

ALTER TABLE evora.journeys
    ADD COLUMN change_seq          bigint      NOT NULL DEFAULT 1,
    ADD COLUMN create_payload_hash varchar(64),
    ADD CONSTRAINT ck_journeys_change_seq CHECK (change_seq >= 1),
    ADD CONSTRAINT ck_journeys_create_payload_hash
        CHECK (create_payload_hash IS NULL OR create_payload_hash ~ '^[0-9a-f]{64}$');

ALTER TABLE evora.journey_routes
    ADD COLUMN change_seq          bigint      NOT NULL DEFAULT 1,
    ADD COLUMN create_payload_hash varchar(64),
    ADD CONSTRAINT ck_journey_routes_change_seq CHECK (change_seq >= 1),
    ADD CONSTRAINT ck_journey_routes_create_payload_hash
        CHECK (create_payload_hash IS NULL OR create_payload_hash ~ '^[0-9a-f]{64}$');

ALTER TABLE evora.charging_sessions
    ADD COLUMN change_seq          bigint      NOT NULL DEFAULT 1,
    ADD COLUMN create_payload_hash varchar(64),
    ADD CONSTRAINT ck_charging_sessions_change_seq CHECK (change_seq >= 1),
    ADD CONSTRAINT ck_charging_sessions_create_payload_hash
        CHECK (create_payload_hash IS NULL OR create_payload_hash ~ '^[0-9a-f]{64}$');

ALTER TABLE evora.battery_consumption_records
    ADD COLUMN change_seq bigint NOT NULL DEFAULT 1,
    ADD CONSTRAINT ck_battery_consumption_change_seq CHECK (change_seq >= 1);

-- -----------------------------------------------------------------------------
-- 3. Backfill existing pre-V8 user data in dependency order (profile -> vehicle ->
--    journey -> route -> charging_session -> battery_record).
-- -----------------------------------------------------------------------------
DO $$
DECLARE
    v_profile record;
    v_row     record;
    v_seq     bigint;
BEGIN
    FOR v_profile IN
        SELECT id, sync_version, updated_at
        FROM evora.user_profiles
        ORDER BY created_at, id
    LOOP
        v_seq := 1;
        UPDATE evora.user_profiles
        SET change_seq = v_seq
        WHERE id = v_profile.id;

        INSERT INTO evora.sync_change_log (
            user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
        VALUES (
            v_profile.id, v_seq, 'USER_PROFILE', v_profile.id, NULL, 'UPSERT',
            v_profile.sync_version, false, NULL, v_profile.updated_at);

        FOR v_row IN
            SELECT id, sync_version, deleted_at, updated_at
            FROM evora.vehicles
            WHERE user_id = v_profile.id
            ORDER BY created_at, id
        LOOP
            v_seq := v_seq + 1;
            UPDATE evora.vehicles SET change_seq = v_seq WHERE id = v_row.id;
            INSERT INTO evora.sync_change_log (
                user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
            VALUES (
                v_profile.id, v_seq, 'VEHICLE', v_row.id, NULL,
                CASE WHEN v_row.deleted_at IS NOT NULL THEN 'DELETE' ELSE 'UPSERT' END,
                v_row.sync_version, v_row.deleted_at IS NOT NULL, v_row.deleted_at, v_row.updated_at);
        END LOOP;

        FOR v_row IN
            SELECT id, sync_version, deleted_at, updated_at
            FROM evora.journeys
            WHERE user_id = v_profile.id
            ORDER BY created_at, id
        LOOP
            v_seq := v_seq + 1;
            UPDATE evora.journeys SET change_seq = v_seq WHERE id = v_row.id;
            INSERT INTO evora.sync_change_log (
                user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
            VALUES (
                v_profile.id, v_seq, 'JOURNEY', v_row.id, NULL,
                CASE WHEN v_row.deleted_at IS NOT NULL THEN 'DELETE' ELSE 'UPSERT' END,
                v_row.sync_version, v_row.deleted_at IS NOT NULL, v_row.deleted_at, v_row.updated_at);
        END LOOP;

        FOR v_row IN
            SELECT r.id, r.journey_id, r.sync_version, r.deleted_at, r.updated_at
            FROM evora.journey_routes r
            JOIN evora.journeys j ON j.id = r.journey_id
            WHERE j.user_id = v_profile.id
            ORDER BY r.created_at, r.id
        LOOP
            v_seq := v_seq + 1;
            UPDATE evora.journey_routes SET change_seq = v_seq WHERE id = v_row.id;
            INSERT INTO evora.sync_change_log (
                user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
            VALUES (
                v_profile.id, v_seq, 'JOURNEY_ROUTE', v_row.id, v_row.journey_id,
                CASE WHEN v_row.deleted_at IS NOT NULL THEN 'DELETE' ELSE 'UPSERT' END,
                v_row.sync_version, v_row.deleted_at IS NOT NULL, v_row.deleted_at, v_row.updated_at);
        END LOOP;

        FOR v_row IN
            SELECT id, journey_id, sync_version, deleted_at, updated_at
            FROM evora.charging_sessions
            WHERE user_id = v_profile.id
            ORDER BY created_at, id
        LOOP
            v_seq := v_seq + 1;
            UPDATE evora.charging_sessions SET change_seq = v_seq WHERE id = v_row.id;
            INSERT INTO evora.sync_change_log (
                user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
            VALUES (
                v_profile.id, v_seq, 'CHARGING_SESSION', v_row.id, v_row.journey_id,
                CASE WHEN v_row.deleted_at IS NOT NULL THEN 'DELETE' ELSE 'UPSERT' END,
                v_row.sync_version, v_row.deleted_at IS NOT NULL, v_row.deleted_at, v_row.updated_at);
        END LOOP;

        FOR v_row IN
            SELECT id, journey_id, sync_version, updated_at
            FROM evora.battery_consumption_records
            WHERE user_id = v_profile.id
            ORDER BY created_at, id
        LOOP
            v_seq := v_seq + 1;
            UPDATE evora.battery_consumption_records SET change_seq = v_seq WHERE id = v_row.id;
            INSERT INTO evora.sync_change_log (
                user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
            VALUES (
                v_profile.id, v_seq, 'BATTERY_RECORD', v_row.id, v_row.journey_id,
                'UPSERT', v_row.sync_version, false, NULL, v_row.updated_at);
        END LOOP;

        INSERT INTO evora.user_sync_state (user_id, last_change_seq, updated_at)
        VALUES (v_profile.id, v_seq, now());
    END LOOP;
END
$$;

-- -----------------------------------------------------------------------------
-- 4. Atomic sequence allocation and trigger functions.
-- -----------------------------------------------------------------------------
CREATE FUNCTION evora.sync_is_deleting_account(p_user_id uuid)
    RETURNS boolean
    LANGUAGE sql
    STABLE
    SET search_path = pg_catalog
AS $$
    SELECT p_user_id IS NOT NULL
       AND pg_catalog.current_setting('evora.deleting_account_id', true) = p_user_id::text;
$$;

CREATE FUNCTION evora.next_user_change_seq(p_user_id uuid)
    RETURNS bigint
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_seq bigint;
BEGIN
    INSERT INTO evora.user_sync_state (user_id, last_change_seq, updated_at)
    VALUES (p_user_id, 1, pg_catalog.clock_timestamp())
    ON CONFLICT (user_id) DO UPDATE
        SET last_change_seq = evora.user_sync_state.last_change_seq + 1,
            updated_at = pg_catalog.clock_timestamp()
    RETURNING last_change_seq INTO v_seq;
    RETURN v_seq;
END
$$;

-- user_profiles triggers
CREATE FUNCTION evora.sync_user_profiles_before_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        NEW.change_seq := 1;
    ELSE
        NEW.change_seq := evora.next_user_change_seq(NEW.id);
    END IF;
    RETURN NEW;
END
$$;

CREATE FUNCTION evora.sync_user_profiles_after_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        INSERT INTO evora.user_sync_state (user_id, last_change_seq, updated_at)
        VALUES (NEW.id, NEW.change_seq, pg_catalog.clock_timestamp())
        ON CONFLICT (user_id) DO NOTHING;
    END IF;

    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        NEW.id, NEW.change_seq, 'USER_PROFILE', NEW.id, NULL, 'UPSERT',
        NEW.sync_version, false, NULL, pg_catalog.clock_timestamp());
    RETURN NULL;
END
$$;

CREATE FUNCTION evora.sync_user_profiles_before_delete()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    PERFORM pg_catalog.set_config('evora.deleting_account_id', OLD.id::text, true);
    RETURN OLD;
END
$$;

-- Shared BEFORE INSERT/UPDATE trigger for direct user_id-bearing tables.
CREATE FUNCTION evora.sync_owned_before_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    IF evora.sync_is_deleting_account(NEW.user_id) THEN
        RETURN NEW;
    END IF;
    -- Let invalid foreign keys fail cleanly on fk_<table>_user instead of vk on user_sync_state.
    IF NOT EXISTS (SELECT 1 FROM evora.user_profiles p WHERE p.id = NEW.user_id) THEN
        RETURN NEW;
    END IF;
    NEW.change_seq := evora.next_user_change_seq(NEW.user_id);
    RETURN NEW;
END
$$;

-- AFTER INSERT/UPDATE for vehicles and journeys (soft-deletable, no parent_id).
CREATE FUNCTION evora.sync_soft_deletable_after_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_entity_type varchar(32) := TG_ARGV[0];
    v_deleted     boolean := (NEW.deleted_at IS NOT NULL);
BEGIN
    IF evora.sync_is_deleting_account(NEW.user_id) THEN
        RETURN NULL;
    END IF;

    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        NEW.user_id, NEW.change_seq, v_entity_type, NEW.id, NULL,
        CASE WHEN v_deleted THEN 'DELETE' ELSE 'UPSERT' END,
        NEW.sync_version, v_deleted, NEW.deleted_at, pg_catalog.clock_timestamp());
    RETURN NULL;
END
$$;

-- AFTER INSERT/UPDATE for charging_sessions (soft-deletable, carries optional journey_id).
CREATE FUNCTION evora.sync_charging_sessions_after_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_deleted boolean := (NEW.deleted_at IS NOT NULL);
BEGIN
    IF evora.sync_is_deleting_account(NEW.user_id) THEN
        RETURN NULL;
    END IF;

    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        NEW.user_id, NEW.change_seq, 'CHARGING_SESSION', NEW.id, NEW.journey_id,
        CASE WHEN v_deleted THEN 'DELETE' ELSE 'UPSERT' END,
        NEW.sync_version, v_deleted, NEW.deleted_at, pg_catalog.clock_timestamp());
    RETURN NULL;
END
$$;

-- AFTER INSERT/UPDATE for battery_consumption_records (append-only observations).
CREATE FUNCTION evora.sync_battery_records_after_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    IF evora.sync_is_deleting_account(NEW.user_id) THEN
        RETURN NULL;
    END IF;

    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        NEW.user_id, NEW.change_seq, 'BATTERY_RECORD', NEW.id, NEW.journey_id,
        'UPSERT', NEW.sync_version, false, NULL, pg_catalog.clock_timestamp());
    RETURN NULL;
END
$$;

-- Shared AFTER DELETE trigger for user_id-bearing tables (outside full account wipe).
CREATE FUNCTION evora.sync_owned_after_delete()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_entity_type varchar(32) := TG_ARGV[0];
    v_seq         bigint;
    v_now         timestamptz := pg_catalog.clock_timestamp();
BEGIN
    IF evora.sync_is_deleting_account(OLD.user_id) THEN
        RETURN NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM evora.user_profiles p WHERE p.id = OLD.user_id) THEN
        RETURN NULL;
    END IF;

    v_seq := evora.next_user_change_seq(OLD.user_id);
    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        OLD.user_id, v_seq, v_entity_type, OLD.id, NULL, 'DELETE',
        GREATEST(OLD.sync_version + 1, 1), true, v_now, v_now);
    RETURN NULL;
END
$$;

-- journey_routes resolves ownership via evora.journeys.
CREATE FUNCTION evora.sync_journeys_before_delete()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
BEGIN
    PERFORM pg_catalog.set_config(
        'evora.dj_' || pg_catalog.replace(OLD.id::text, '-', ''),
        OLD.user_id::text,
        true);
    RETURN OLD;
END
$$;

CREATE FUNCTION evora.sync_journey_routes_before_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_user_id uuid;
BEGIN
    SELECT j.user_id INTO v_user_id FROM evora.journeys j WHERE j.id = NEW.journey_id;
    IF v_user_id IS NULL OR evora.sync_is_deleting_account(v_user_id) THEN
        RETURN NEW;
    END IF;
    NEW.change_seq := evora.next_user_change_seq(v_user_id);
    RETURN NEW;
END
$$;

CREATE FUNCTION evora.sync_journey_routes_after_write()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_user_id uuid;
    v_deleted boolean := (NEW.deleted_at IS NOT NULL);
BEGIN
    SELECT j.user_id INTO v_user_id FROM evora.journeys j WHERE j.id = NEW.journey_id;
    IF v_user_id IS NULL OR evora.sync_is_deleting_account(v_user_id) THEN
        RETURN NULL;
    END IF;

    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        v_user_id, NEW.change_seq, 'JOURNEY_ROUTE', NEW.id, NEW.journey_id,
        CASE WHEN v_deleted THEN 'DELETE' ELSE 'UPSERT' END,
        NEW.sync_version, v_deleted, NEW.deleted_at, pg_catalog.clock_timestamp());
    RETURN NULL;
END
$$;

CREATE FUNCTION evora.sync_journey_routes_after_delete()
    RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog
AS $$
DECLARE
    v_user_id uuid;
    v_stashed text;
    v_seq     bigint;
    v_now     timestamptz := pg_catalog.clock_timestamp();
BEGIN
    SELECT j.user_id INTO v_user_id FROM evora.journeys j WHERE j.id = OLD.journey_id;
    IF v_user_id IS NULL THEN
        v_stashed := pg_catalog.current_setting(
            'evora.dj_' || pg_catalog.replace(OLD.journey_id::text, '-', ''), true);
        IF v_stashed IS NOT NULL AND v_stashed <> '' THEN
            v_user_id := v_stashed::uuid;
        END IF;
    END IF;

    IF v_user_id IS NULL OR evora.sync_is_deleting_account(v_user_id) THEN
        RETURN NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM evora.user_profiles p WHERE p.id = v_user_id) THEN
        RETURN NULL;
    END IF;

    v_seq := evora.next_user_change_seq(v_user_id);
    INSERT INTO evora.sync_change_log (
        user_id, change_seq, entity_type, entity_id, parent_id, operation, sync_version, deleted, deleted_at, occurred_at)
    VALUES (
        v_user_id, v_seq, 'JOURNEY_ROUTE', OLD.id, OLD.journey_id, 'DELETE',
        GREATEST(OLD.sync_version + 1, 1), true, v_now, v_now);
    RETURN NULL;
END
$$;

-- -----------------------------------------------------------------------------
-- 5. Attach triggers to all 6 user-owned tables.
-- -----------------------------------------------------------------------------
CREATE TRIGGER tr_user_profiles_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.user_profiles
    FOR EACH ROW EXECUTE FUNCTION evora.sync_user_profiles_before_write();

CREATE TRIGGER tr_user_profiles_sync_after_write
    AFTER INSERT OR UPDATE ON evora.user_profiles
    FOR EACH ROW EXECUTE FUNCTION evora.sync_user_profiles_after_write();

CREATE TRIGGER tr_user_profiles_mark_account_delete
    BEFORE DELETE ON evora.user_profiles
    FOR EACH ROW EXECUTE FUNCTION evora.sync_user_profiles_before_delete();

CREATE TRIGGER tr_vehicles_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.vehicles
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_before_write();

CREATE TRIGGER tr_vehicles_sync_after_write
    AFTER INSERT OR UPDATE ON evora.vehicles
    FOR EACH ROW EXECUTE FUNCTION evora.sync_soft_deletable_after_write('VEHICLE');

CREATE TRIGGER tr_vehicles_sync_after_delete
    AFTER DELETE ON evora.vehicles
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_after_delete('VEHICLE');

CREATE TRIGGER tr_journeys_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.journeys
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_before_write();

CREATE TRIGGER tr_journeys_sync_after_write
    AFTER INSERT OR UPDATE ON evora.journeys
    FOR EACH ROW EXECUTE FUNCTION evora.sync_soft_deletable_after_write('JOURNEY');

CREATE TRIGGER tr_journeys_sync_before_delete
    BEFORE DELETE ON evora.journeys
    FOR EACH ROW EXECUTE FUNCTION evora.sync_journeys_before_delete();

CREATE TRIGGER tr_journeys_sync_after_delete
    AFTER DELETE ON evora.journeys
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_after_delete('JOURNEY');

CREATE TRIGGER tr_journey_routes_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.journey_routes
    FOR EACH ROW EXECUTE FUNCTION evora.sync_journey_routes_before_write();

CREATE TRIGGER tr_journey_routes_sync_after_write
    AFTER INSERT OR UPDATE ON evora.journey_routes
    FOR EACH ROW EXECUTE FUNCTION evora.sync_journey_routes_after_write();

CREATE TRIGGER tr_journey_routes_sync_after_delete
    AFTER DELETE ON evora.journey_routes
    FOR EACH ROW EXECUTE FUNCTION evora.sync_journey_routes_after_delete();

CREATE TRIGGER tr_charging_sessions_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.charging_sessions
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_before_write();

CREATE TRIGGER tr_charging_sessions_sync_after_write
    AFTER INSERT OR UPDATE ON evora.charging_sessions
    FOR EACH ROW EXECUTE FUNCTION evora.sync_charging_sessions_after_write();

CREATE TRIGGER tr_charging_sessions_sync_after_delete
    AFTER DELETE ON evora.charging_sessions
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_after_delete('CHARGING_SESSION');

CREATE TRIGGER tr_battery_records_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.battery_consumption_records
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_before_write();

CREATE TRIGGER tr_battery_records_sync_after_write
    AFTER INSERT OR UPDATE ON evora.battery_consumption_records
    FOR EACH ROW EXECUTE FUNCTION evora.sync_battery_records_after_write();

CREATE TRIGGER tr_battery_records_sync_after_delete
    AFTER DELETE ON evora.battery_consumption_records
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_after_delete('BATTERY_RECORD');
