package com.evora.backend.entity.enums;

/**
 * Preferred distance display unit.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum DistanceUnit {
    KM,
    MI
}
