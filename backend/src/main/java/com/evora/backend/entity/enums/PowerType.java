package com.evora.backend.entity.enums;

/**
 * Electrical supply type of a connector.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum PowerType {
    AC_1_PHASE,
    AC_3_PHASE,
    DC
}
