package com.evora.backend.dto.journey;

import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.enums.ConfidenceLevel;
import com.evora.backend.entity.enums.RouteSource;
import com.fasterxml.jackson.annotation.JsonRawValue;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A route snapshot of one of the caller's journeys.
 *
 * @param waypointsSummary the stored JSON, emitted as JSON (not as a string); {@code null} when absent
 */
public record JourneyRouteResponse(
        UUID id,
        UUID journeyId,
        int routeVersion,
        RouteSource routeSource,
        BigDecimal totalDistanceKm,
        int estimatedDurationMinutes,
        BigDecimal estimatedEnergyKwh,
        BigDecimal estimatedArrivalSocPct,
        int predictedChargingStops,
        String encodedPolyline,
        @JsonRawValue String waypointsSummary,
        ConfidenceLevel confidenceLevel,
        boolean selected,
        long syncVersion,
        long changeSeq,
        Instant clientUpdatedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static JourneyRouteResponse from(JourneyRoute route) {
        return new JourneyRouteResponse(
                route.getId(),
                route.getJourneyId(),
                route.getRouteVersion(),
                route.getRouteSource(),
                route.getTotalDistanceKm(),
                route.getEstimatedDurationMinutes(),
                route.getEstimatedEnergyKwh(),
                route.getEstimatedArrivalSocPct(),
                route.getPredictedChargingStops(),
                route.getEncodedPolyline(),
                route.getWaypointsSummaryJson(),
                route.getConfidenceLevel(),
                route.isSelected(),
                route.getSyncVersion(),
                route.getChangeSeq(),
                route.getClientUpdatedAt(),
                route.getCreatedAt(),
                route.getUpdatedAt());
    }
}
