package com.evora.backend.entity.enums;

/**
 * Origin of a route snapshot.
 * Persisted as {@code VARCHAR} constrained by a {@code CHECK} constraint in the Flyway migrations.
 */
public enum RouteSource {
    ONLINE_PLANNER,
    OFFLINE_CACHE,
    AGENTIC_REROUTE,
    MANUAL
}
