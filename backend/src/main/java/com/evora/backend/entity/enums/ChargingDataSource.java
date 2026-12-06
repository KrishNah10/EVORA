package com.evora.backend.entity.enums;

/**
 * Provenance of charging session data.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum ChargingDataSource {
    TELEMETRY,
    CPO_RECEIPT,
    ESTIMATED,
    MANUAL
}
