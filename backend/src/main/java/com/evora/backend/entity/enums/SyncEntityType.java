package com.evora.backend.entity.enums;

/** Resource types tracked in the durable per-user incremental sync feed ({@code evora.sync_change_log}). */
public enum SyncEntityType {
    USER_PROFILE,
    VEHICLE,
    JOURNEY,
    JOURNEY_ROUTE,
    CHARGING_SESSION,
    BATTERY_RECORD
}
