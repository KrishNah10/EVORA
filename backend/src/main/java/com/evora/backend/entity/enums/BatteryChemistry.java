package com.evora.backend.entity.enums;

/**
 * Battery cell chemistry.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum BatteryChemistry {
    LFP,
    NMC,
    NCA,
    LTO,
    OTHER
}
