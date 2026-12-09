package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.session.ChargingSessionResponse;
import com.evora.backend.dto.session.ChargingSessionSummaryResponse;
import com.evora.backend.dto.session.CreateChargingSessionRequest;
import com.evora.backend.dto.session.UpdateChargingSessionRequest;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.ChargingSessionService;
import com.evora.backend.service.ChargingSessionSummaryService;
import com.evora.backend.service.IdempotentResult;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Charging sessions of the authenticated caller's vehicles. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/charging-sessions")
public class ChargingSessionController {

    private final ChargingSessionService sessions;
    private final ChargingSessionSummaryService summaries;

    public ChargingSessionController(ChargingSessionService sessions, ChargingSessionSummaryService summaries) {
        this.summaries = summaries;
        this.sessions = sessions;
    }

    @GetMapping
    public List<ChargingSessionResponse> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID journeyId) {
        return sessions.list(AuthenticatedUser.from(jwt), journeyId);
    }

    @GetMapping("/summary")
    public ChargingSessionSummaryResponse summary(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID vehicleId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return summaries.summary(AuthenticatedUser.from(jwt), vehicleId, from, to);
    }

    @GetMapping("/{sessionId}")
    public ChargingSessionResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId) {
        return sessions.get(AuthenticatedUser.from(jwt), sessionId);
    }

    @PostMapping
    public ResponseEntity<ChargingSessionResponse> create(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateChargingSessionRequest request) {
        IdempotentResult<ChargingSessionResponse> result = sessions.create(AuthenticatedUser.from(jwt), request);
        if (result.replay()) {
            return ResponseEntity.ok().header("Idempotent-Replay", "true").body(result.body());
        }
        return ResponseEntity.created(URI.create("/api/v1/charging-sessions/" + result.body().id()))
                .body(result.body());
    }

    @PatchMapping("/{sessionId}")
    public ChargingSessionResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId,
            @Valid @RequestBody UpdateChargingSessionRequest request) {
        return sessions.update(AuthenticatedUser.from(jwt), sessionId, request);
    }

    @DeleteMapping("/{sessionId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId,
            @RequestParam(name = "expectedSyncVersion", required = false) Long expectedSyncVersion) {
        sessions.delete(AuthenticatedUser.from(jwt), sessionId, expectedSyncVersion);
        return ResponseEntity.noContent().build();
    }
}
