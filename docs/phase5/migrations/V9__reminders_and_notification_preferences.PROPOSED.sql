-- =============================================================================
-- V9 (PROPOSAL, NOT APPLIED): reminders and notification preferences (Phase 5 M6)
--
-- STATUS: awaiting Krishna's review and authorization. This file is deliberately
-- kept OUTSIDE backend/src/main/resources/db/migration so that Flyway cannot apply
-- it to any database. After approval it is copied there unchanged as
-- V9__reminders_and_notification_preferences.sql.
--
-- Additive only: one new table, new nullable/defaulted columns on user_profiles,
-- and a widened CHECK on sync_change_log.entity_type. No table or column is
-- dropped, no data is deleted or rewritten.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Notification preferences: columns on user_profiles, so they sync with the
--    profile (USER_PROFILE entity) and need no new feed entity type.
-- -----------------------------------------------------------------------------
ALTER TABLE evora.user_profiles
    ADD COLUMN reminders_enabled       boolean      NOT NULL DEFAULT true,
    ADD COLUMN low_battery_alert_pct   numeric(5, 2),
    ADD COLUMN quiet_hours_start       time,
    ADD COLUMN quiet_hours_end         time,
    ADD CONSTRAINT ck_user_profiles_low_battery_alert
        CHECK (low_battery_alert_pct IS NULL OR low_battery_alert_pct BETWEEN 5 AND 50),
    ADD CONSTRAINT ck_user_profiles_quiet_hours
        CHECK ((quiet_hours_start IS NULL) = (quiet_hours_end IS NULL));

COMMENT ON COLUMN evora.user_profiles.low_battery_alert_pct IS
    'Device-side alert threshold; NULL = no low-battery alert. Alerts are local notifications, never server push.';

-- -----------------------------------------------------------------------------
-- 2. Reminders: user-owned, offline-first (client ids, sync_version, soft delete).
-- -----------------------------------------------------------------------------
CREATE TABLE evora.reminders (
    id                  uuid          NOT NULL,
    user_id             uuid          NOT NULL,
    vehicle_id          uuid,
    journey_id          uuid,
    reminder_type       varchar(24)   NOT NULL,
    title               varchar(120)  NOT NULL,
    note                varchar(500),
    due_at              timestamptz   NOT NULL,
    repeat_every_days   integer,
    reminder_status     varchar(16)   NOT NULL DEFAULT 'ACTIVE',
    completed_at        timestamptz,
    sync_version        bigint        NOT NULL DEFAULT 1,
    change_seq          bigint        NOT NULL DEFAULT 1,
    create_payload_hash varchar(64),
    client_updated_at   timestamptz,
    deleted_at          timestamptz,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_reminders PRIMARY KEY (id),
    CONSTRAINT fk_reminders_user FOREIGN KEY (user_id)
        REFERENCES evora.user_profiles (id) ON DELETE CASCADE,
    CONSTRAINT fk_reminders_user_vehicle FOREIGN KEY (user_id, vehicle_id)
        REFERENCES evora.vehicles (user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_reminders_user_journey FOREIGN KEY (user_id, journey_id)
        REFERENCES evora.journeys (user_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_reminders_type CHECK (reminder_type IN
        ('CHARGE_BY', 'JOURNEY_DEPARTURE', 'SERVICE_DUE', 'TYRE_CHECK', 'CUSTOM')),
    CONSTRAINT ck_reminders_status CHECK (reminder_status IN ('ACTIVE', 'COMPLETED', 'DISMISSED')),
    CONSTRAINT ck_reminders_completed_at
        CHECK ((reminder_status = 'COMPLETED') = (completed_at IS NOT NULL)),
    CONSTRAINT ck_reminders_journey_type
        CHECK (journey_id IS NULL OR reminder_type = 'JOURNEY_DEPARTURE'),
    CONSTRAINT ck_reminders_repeat CHECK (repeat_every_days IS NULL OR repeat_every_days BETWEEN 1 AND 366),
    CONSTRAINT ck_reminders_title CHECK (length(btrim(title)) > 0),
    CONSTRAINT ck_reminders_sync_version CHECK (sync_version >= 1),
    CONSTRAINT ck_reminders_change_seq CHECK (change_seq >= 1),
    CONSTRAINT ck_reminders_create_payload_hash
        CHECK (create_payload_hash IS NULL OR create_payload_hash ~ '^[0-9a-f]{64}$')
);

COMMENT ON TABLE evora.reminders IS
    'User-owned reminders, delivered as local notifications on the device; the server only stores and syncs them.';

CREATE INDEX idx_reminders_user_due
    ON evora.reminders (user_id, due_at) WHERE deleted_at IS NULL AND reminder_status = 'ACTIVE';

CREATE INDEX idx_reminders_vehicle
    ON evora.reminders (vehicle_id) WHERE vehicle_id IS NOT NULL;

CREATE INDEX idx_reminders_journey
    ON evora.reminders (journey_id) WHERE journey_id IS NOT NULL;

-- -----------------------------------------------------------------------------
-- 3. Sync feed: allow the REMINDER entity type (constraint widened, not narrowed;
--    every existing row still satisfies it) and reuse the V8 trigger functions.
-- -----------------------------------------------------------------------------
ALTER TABLE evora.sync_change_log
    DROP CONSTRAINT ck_sync_change_log_entity_type,
    ADD CONSTRAINT ck_sync_change_log_entity_type CHECK (entity_type IN (
        'USER_PROFILE', 'VEHICLE', 'JOURNEY', 'JOURNEY_ROUTE', 'CHARGING_SESSION', 'BATTERY_RECORD', 'REMINDER'));

CREATE TRIGGER tr_reminders_sync_before_write
    BEFORE INSERT OR UPDATE ON evora.reminders
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_before_write();

CREATE TRIGGER tr_reminders_sync_after_write
    AFTER INSERT OR UPDATE ON evora.reminders
    FOR EACH ROW EXECUTE FUNCTION evora.sync_soft_deletable_after_write('REMINDER');

CREATE TRIGGER tr_reminders_sync_after_delete
    AFTER DELETE ON evora.reminders
    FOR EACH ROW EXECUTE FUNCTION evora.sync_owned_after_delete('REMINDER');
