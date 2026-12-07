package com.evora.backend.entity.enums;

/**
 * Driven axles as published by the manufacturer ({@code AWD} covers Tata's "QWD" dual-motor layout).
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum DriveLayout {
    FWD,
    RWD,
    AWD
}
