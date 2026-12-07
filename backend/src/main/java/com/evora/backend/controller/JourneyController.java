package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.journey.CreateJourneyRequest;
import com.evora.backend.dto.journey.CreateJourneyRouteRequest;
import com.evora.backend.dto.journey.JourneyResponse;
import com.evora.backend.dto.journey.JourneyRouteResponse;
import com.evora.backend.dto.journey.UpdateJourneyRequest;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.JourneyService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Journeys and route snapshots owned by the authenticated caller. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/journeys")
public class JourneyController {

    private final JourneyService journeys;

    public JourneyController(JourneyService journeys) {
        this.journeys = journeys;
    }

    @GetMapping
    public List<JourneyResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return journeys.list(AuthenticatedUser.from(jwt));
    }

    @GetMapping("/{journeyId}")
    public JourneyResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID journeyId) {
        return journeys.get(AuthenticatedUser.from(jwt), journeyId);
    }

    @PostMapping
    public ResponseEntity<JourneyResponse> create(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateJourneyRequest request) {
        JourneyResponse created = journeys.create(AuthenticatedUser.from(jwt), request);
        return ResponseEntity.created(URI.create("/api/v1/journeys/" + created.id())).body(created);
    }

    @PatchMapping("/{journeyId}")
    public JourneyResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID journeyId,
            @Valid @RequestBody UpdateJourneyRequest request) {
        return journeys.update(AuthenticatedUser.from(jwt), journeyId, request);
    }

    @DeleteMapping("/{journeyId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID journeyId) {
        journeys.delete(AuthenticatedUser.from(jwt), journeyId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{journeyId}/routes")
    public List<JourneyRouteResponse> listRoutes(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID journeyId) {
        return journeys.listRoutes(AuthenticatedUser.from(jwt), journeyId);
    }

    @GetMapping("/{journeyId}/routes/{routeId}")
    public JourneyRouteResponse getRoute(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID journeyId,
            @PathVariable UUID routeId) {
        return journeys.getRoute(AuthenticatedUser.from(jwt), journeyId, routeId);
    }

    @PostMapping("/{journeyId}/routes")
    public ResponseEntity<JourneyRouteResponse> createRoute(@AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID journeyId, @Valid @RequestBody CreateJourneyRouteRequest request) {
        JourneyRouteResponse created = journeys.createRoute(AuthenticatedUser.from(jwt), journeyId, request);
        return ResponseEntity.created(URI.create("/api/v1/journeys/" + journeyId + "/routes/" + created.id()))
                .body(created);
    }

    @PostMapping("/{journeyId}/routes/{routeId}/select")
    public JourneyRouteResponse selectRoute(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID journeyId,
            @PathVariable UUID routeId) {
        return journeys.selectRoute(AuthenticatedUser.from(jwt), journeyId, routeId);
    }
}
