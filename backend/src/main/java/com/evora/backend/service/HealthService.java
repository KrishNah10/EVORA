package com.evora.backend.service;

import com.evora.backend.dto.HealthResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Provides application health metadata for the EVORA backend API.
 */
@Service
public class HealthService {

    private static final String STATUS_UP = "UP";

    private final String applicationName;

    public HealthService(@Value("${spring.application.name:EVORA Backend}") String applicationName) {
        this.applicationName = applicationName;
    }

    /**
     * Returns the current health status and application identifier.
     *
     * @return current {@link HealthResponse}
     */
    public HealthResponse getHealthStatus() {
        return new HealthResponse(STATUS_UP, applicationName);
    }
}
