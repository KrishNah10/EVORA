package com.evora.backend.dto.journey;

import com.evora.backend.entity.enums.ConfidenceLevel;
import com.evora.backend.entity.enums.RouteSource;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * A route snapshot for a journey (computed on the device, by a future server-side planner, or entered
 * manually). The server assigns {@code routeVersion}.
 *
 * @param id               optional client-generated UUID
 * @param waypointsSummary optional JSON object or array (at most 64 KiB) describing stops and waypoints
 * @param selected         make this the journey's selected route (any previously selected route is unselected)
 */
public record CreateJourneyRouteRequest(
        UUID id,
        @NotNull RouteSource routeSource,
        @NotNull @DecimalMin("0.000") @Digits(integer = 7, fraction = 3) BigDecimal totalDistanceKm,
        @NotNull @Min(0) @Max(100_000) Integer estimatedDurationMinutes,
        @NotNull @DecimalMin("0.000") @Digits(integer = 5, fraction = 3) BigDecimal estimatedEnergyKwh,
        @NotNull @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2)
        BigDecimal estimatedArrivalSocPct,
        @Min(0) @Max(100) Integer predictedChargingStops,
        @Size(max = 200_000) String encodedPolyline,
        JsonNode waypointsSummary,
        ConfidenceLevel confidenceLevel,
        Boolean selected,
        Instant clientUpdatedAt) {
}
