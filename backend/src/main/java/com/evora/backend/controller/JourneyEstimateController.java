package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.journey.JourneyEstimateRequest;
import com.evora.backend.dto.journey.JourneyEstimateResponse;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.JourneyEstimateService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Energy estimates for planned trips. A calculation, not a resource: {@code POST} because the inputs are a body,
 * {@code 200} because nothing is created.
 */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/journey-estimates")
public class JourneyEstimateController {

    private final JourneyEstimateService estimates;

    public JourneyEstimateController(JourneyEstimateService estimates) {
        this.estimates = estimates;
    }

    @PostMapping
    public JourneyEstimateResponse estimate(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody JourneyEstimateRequest request) {
        return estimates.estimate(AuthenticatedUser.from(jwt), request);
    }
}
