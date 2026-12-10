package com.evora.backend.dto.journey;

import com.evora.backend.dto.insight.DataProvenance;
import com.evora.backend.entity.enums.ConfidenceLevel;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A deterministic, offline-reproducible energy estimate for a trip. It is always an estimate
 * ({@code provenance = ESTIMATED}); every input is reported with its basis, and {@link #limitations} says what it
 * does not account for. No traffic, route availability or live data is used or implied.
 *
 * @param energyKwh           {@code distance.km x efficiency.whPerKm / 1000}; {@code null} when no efficiency
 *                            figure exists
 * @param arrivalSocPct       {@code initialSocPct - energyKwh / capacity.kwh x 100}; may be negative, meaning the
 *                            battery would run out before arrival
 * @param chargingNeeded      {@code arrivalSocPct < targetArrivalSocPct}
 * @param minimumChargingStops lower bound on stops, assuming each stop charges from the reserve to the vehicle's
 *                            charge target; see {@link #chargingStopBasis}
 * @param drivingMinutes      driving time only, at {@link #assumedAverageSpeedKmh}; excludes charging time
 * @param unavailableReason   {@code NO_EFFICIENCY_DATA} when neither observed nor catalogue efficiency exists
 */
public record JourneyEstimateResponse(
        UUID vehicleId,
        DataProvenance provenance,
        ConfidenceLevel confidenceLevel,
        Distance distance,
        EfficiencyUsed efficiency,
        Capacity capacity,
        BigDecimal initialSocPct,
        BigDecimal targetArrivalSocPct,
        BigDecimal energyKwh,
        BigDecimal arrivalSocPct,
        Boolean chargingNeeded,
        Integer minimumChargingStops,
        String chargingStopBasis,
        Integer drivingMinutes,
        int assumedAverageSpeedKmh,
        List<String> limitations,
        String unavailableReason) {

    /**
     * @param basis         {@code ROAD_DISTANCE_PROVIDED} or {@code STRAIGHT_LINE_WITH_DETOUR_FACTOR}
     * @param detourFactor  the factor applied to the straight line; {@code null} when the road distance was given
     */
    public record Distance(BigDecimal km, String basis, BigDecimal straightLineKm, BigDecimal detourFactor) {
    }

    /**
     * @param source              {@code OBSERVED} (this vehicle's measured readings) or {@code CATALOGUE}
     * @param provenance          {@code MEASURED} or {@code CATALOGUE}
     * @param observedDistanceKm  measured distance behind an observed figure; {@code null} for the catalogue
     * @param observedWindowDays  how far back readings were considered
     */
    public record EfficiencyUsed(BigDecimal whPerKm, String source, DataProvenance provenance,
            BigDecimal observedDistanceKm, int observedWindowDays) {
    }

    /** @param basis {@code USABLE} or {@code NOMINAL} (nominal is used only when no usable figure is published) */
    public record Capacity(BigDecimal kwh, String basis, DataProvenance provenance) {
    }
}
