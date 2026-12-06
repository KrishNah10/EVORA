package com.evora.backend.entity.enums;

/**
 * Confidence in an estimate.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum ConfidenceLevel {
    HIGH,
    MEDIUM,
    LOW
}
