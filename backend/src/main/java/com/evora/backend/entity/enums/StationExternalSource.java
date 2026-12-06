package com.evora.backend.entity.enums;

/**
 * Upstream catalog a charging station was imported from.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum StationExternalSource {
    OCPI,
    OPEN_CHARGE_MAP,
    CPO_FEED,
    USER_REPORTED
}
