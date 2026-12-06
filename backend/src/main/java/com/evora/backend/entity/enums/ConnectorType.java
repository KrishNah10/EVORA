package com.evora.backend.entity.enums;

/**
 * Charging connector standard.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum ConnectorType {
    TYPE_2,
    CCS2,
    CHADEMO,
    GB_T,
    BHARAT_AC_001,
    BHARAT_DC_001,
    IS_17017_2_6,
    PROPRIETARY_2W
}
