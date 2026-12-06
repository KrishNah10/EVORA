package com.evora.backend.entity.enums;

/**
 * Provenance of a state-of-charge reading.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum SocSource {
    TELEMETRY_OBD,
    TELEMETRY_OEM,
    ESTIMATED,
    MANUAL
}
