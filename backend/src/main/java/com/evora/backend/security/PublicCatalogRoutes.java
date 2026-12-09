package com.evora.backend.security;

/**
 * Canonical definition of the anonymous, token-ignoring public catalogue GET routes.
 * The four patterns also cover {@code /api/v1/stations/nearby}, which is a single child segment of
 * {@code /api/v1/stations} and is intentionally public (Phase 5 M4).
 * Shared across {@link com.evora.backend.config.SecurityConfig},
 * {@link com.evora.backend.config.PublicCatalogRateLimitFilter}, and {@link DeletedAccountGuard}
 * so route boundaries cannot drift.
 */
public final class PublicCatalogRoutes {

    public static final String BATTERY_SPECS = "/api/v1/battery-specs";
    public static final String BATTERY_SPEC_BY_ID = "/api/v1/battery-specs/{specId}";
    public static final String STATIONS = "/api/v1/stations";
    public static final String STATION_BY_ID = "/api/v1/stations/{stationId}";

    private PublicCatalogRoutes() {
    }

    public static String[] patterns() {
        return new String[] {BATTERY_SPECS, BATTERY_SPEC_BY_ID, STATIONS, STATION_BY_ID};
    }

    /** Matches exact collection paths or a single non-empty child segment without additional slashes. */
    public static boolean isPublicCatalogGetUri(String uri) {
        return isCollectionOrSingleChild(uri, BATTERY_SPECS)
                || isCollectionOrSingleChild(uri, STATIONS);
    }

    private static boolean isCollectionOrSingleChild(String uri, String base) {
        if (uri == null) {
            return false;
        }
        if (base.equals(uri)) {
            return true;
        }
        String prefix = base + "/";
        if (!uri.startsWith(prefix)) {
            return false;
        }
        String suffix = uri.substring(prefix.length());
        return !suffix.isEmpty() && suffix.indexOf('/') < 0;
    }
}
