package com.evora.backend.entity.enums;

/**
 * Lifecycle status of a user vehicle.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum VehicleStatus {
    ACTIVE,
    ARCHIVED
}
