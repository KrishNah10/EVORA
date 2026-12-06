package com.evora.backend.entity.enums;

/**
 * How (if at all) a vehicle can report live telemetry.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum TelemetryCapability {
    NONE,
    OBD_BLE,
    OEM_CLOUD_API,
    HYBRID
}
