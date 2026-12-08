package com.evora.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PublicCatalogRoutesTest {

    @Test
    void matchesOnlyExactFourPublicCatalogRoutes() {
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/battery-specs")).isTrue();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/battery-specs/123")).isTrue();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/stations")).isTrue();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/stations/456")).isTrue();

        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri(null)).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/battery-specs/")).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/battery-specs/123/extra")).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/stations/")).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/stations/456/extra")).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/api/v1/health")).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/actuator/health")).isFalse();
        assertThat(PublicCatalogRoutes.isPublicCatalogGetUri("/v3/api-docs")).isFalse();
    }
}
