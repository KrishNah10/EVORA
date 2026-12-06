package com.evora.backend.entity.enums;

/**
 * Availability of an individual connector.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum ConnectorAvailabilityStatus {
    AVAILABLE,
    OCCUPIED,
    OUT_OF_ORDER,
    RESERVED,
    UNKNOWN
}
