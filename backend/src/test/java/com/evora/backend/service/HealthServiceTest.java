package com.evora.backend.service;

import com.evora.backend.dto.HealthResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HealthServiceTest {

    @Test
    void getHealthStatusReturnsUpAndConfiguredApplicationName() {
        HealthService healthService = new HealthService("EVORA Backend");

        HealthResponse response = healthService.getHealthStatus();

        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.application()).isEqualTo("EVORA Backend");
    }
}
