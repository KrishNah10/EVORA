package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.insight.BatteryInsightHistoryResponse;
import com.evora.backend.dto.insight.BatteryInsightsResponse;
import com.evora.backend.dto.insight.HistoryBucket;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.BatteryInsightService;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only battery health and energy insights for one of the authenticated caller's vehicles. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/battery-insights")
public class BatteryInsightController {

    private final BatteryInsightService insights;

    public BatteryInsightController(BatteryInsightService insights) {
        this.insights = insights;
    }

    @GetMapping
    public BatteryInsightsResponse summary(@AuthenticationPrincipal Jwt jwt,
            @RequestParam UUID vehicleId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return insights.summary(AuthenticatedUser.from(jwt), vehicleId, from, to);
    }

    @GetMapping("/history")
    public BatteryInsightHistoryResponse history(@AuthenticationPrincipal Jwt jwt,
            @RequestParam UUID vehicleId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) HistoryBucket bucket) {
        return insights.history(AuthenticatedUser.from(jwt), vehicleId, from, to, bucket);
    }
}
