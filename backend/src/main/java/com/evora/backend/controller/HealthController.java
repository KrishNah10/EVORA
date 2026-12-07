package com.evora.backend.controller;

import com.evora.backend.dto.HealthResponse;
import com.evora.backend.service.HealthService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing the versioned health endpoint.
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }

    /**
     * Reports basic backend availability.
     *
     * @return HTTP 200 with application status payload
     */
    @GetMapping
    @Operation(summary = "Check API availability", security = {})
    public ResponseEntity<HealthResponse> getHealth() {
        return ResponseEntity.ok(healthService.getHealthStatus());
    }
}
