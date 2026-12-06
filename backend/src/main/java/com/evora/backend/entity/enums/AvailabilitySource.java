package com.evora.backend.entity.enums;

/**
 * Provenance of a station or connector availability state.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum AvailabilitySource {
    LIVE_TELEMETRY,
    CACHED_FEED,
    COMMUNITY_REPORTED,
    ESTIMATED
}
