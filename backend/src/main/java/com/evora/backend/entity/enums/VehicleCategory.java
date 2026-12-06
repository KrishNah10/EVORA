package com.evora.backend.entity.enums;

/**
 * EV category used across the Indian market.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum VehicleCategory {
    TWO_WHEELER,
    THREE_WHEELER,
    FOUR_WHEELER,
    COMMERCIAL
}
