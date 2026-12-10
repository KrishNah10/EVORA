package com.evora.backend.service;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.insight.DataProvenance;
import com.evora.backend.dto.insight.EnergyEfficiency;
import com.evora.backend.dto.journey.JourneyEstimateRequest;
import com.evora.backend.dto.journey.JourneyEstimateResponse;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.ConfidenceLevel;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.repository.BatteryInsightQueries;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Energy estimate for a planned trip, computed from published formulas so the app can reproduce it offline. No
 * external routing, traffic or map service is called; nothing is stored.
 */
@Service
@DatabaseBacked
public class JourneyEstimateService {

    /** Mean Earth radius (IUGG), km. */
    static final double EARTH_RADIUS_KM = 6371.0088;
    /** Typical ratio of road distance to straight-line distance; applied only when no road distance is given. */
    static final BigDecimal DETOUR_FACTOR = new BigDecimal("1.30");
    static final int ASSUMED_AVERAGE_SPEED_KMH = 50;
    static final int OBSERVED_WINDOW_DAYS = 90;
    /** Measured driving needed before the vehicle's own efficiency replaces the catalogue figure. */
    static final BigDecimal MIN_OBSERVED_DISTANCE_KM = new BigDecimal("50");
    /** A road cannot be shorter than the straight line; 1 % tolerance for coordinate rounding. */
    private static final BigDecimal ROAD_TOLERANCE = new BigDecimal("0.99");
    static final String CHARGING_STOP_BASIS =
            "ceil(energy still needed after using the battery down to the arrival target"
                    + " / energy added per stop charging from the reserve to the charge target)";

    private final VehicleRepository vehicles;
    private final VehicleBatterySpecRepository specs;
    private final BatteryInsightQueries insights;

    public JourneyEstimateService(VehicleRepository vehicles, VehicleBatterySpecRepository specs,
            BatteryInsightQueries insights) {
        this.vehicles = vehicles;
        this.specs = specs;
        this.insights = insights;
    }

    @Transactional(readOnly = true)
    public JourneyEstimateResponse estimate(AuthenticatedUser user, JourneyEstimateRequest request) {
        Vehicle vehicle = vehicles.findByIdAndUserIdAndDeletedAtIsNull(request.vehicleId(), user.id())
                // Same 400 as journeys and sessions: whether the vehicle is missing, deleted or someone else's is not revealed.
                .orElseThrow(() -> new InvalidRequestException("vehicleId", "does not reference one of your vehicles"));
        VehicleBatterySpec spec = specs.findById(vehicle.getBatterySpecId())
                .orElseThrow(() -> new IllegalStateException("vehicle without battery spec"));
        BigDecimal target = request.targetArrivalSocPct() != null ? request.targetArrivalSocPct()
                : vehicle.getMinReserveSocPct();

        List<String> limitations = new ArrayList<>(List.of("NO_LIVE_TRAFFIC", "NO_ELEVATION", "NO_WEATHER",
                "NO_CHARGER_AVAILABILITY", "DRIVING_TIME_EXCLUDES_CHARGING"));
        JourneyEstimateResponse.Distance distance = distance(request);
        if (distance.detourFactor() != null) {
            limitations.addFirst("NO_ROUTE_GEOMETRY");
        }
        JourneyEstimateResponse.EfficiencyUsed efficiency = efficiency(user, vehicle, spec);
        JourneyEstimateResponse.Capacity capacity = spec.getUsableCapacityKwh() != null
                ? new JourneyEstimateResponse.Capacity(spec.getUsableCapacityKwh(), "USABLE", DataProvenance.CATALOGUE)
                : new JourneyEstimateResponse.Capacity(spec.getNominalCapacityKwh(), "NOMINAL", DataProvenance.CATALOGUE);
        Integer drivingMinutes = distance.km().multiply(BigDecimal.valueOf(60))
                .divide(BigDecimal.valueOf(ASSUMED_AVERAGE_SPEED_KMH), 0, RoundingMode.CEILING).intValueExact();

        if (efficiency == null) {
            return new JourneyEstimateResponse(vehicle.getId(), DataProvenance.ESTIMATED, ConfidenceLevel.LOW,
                    distance, null, capacity, request.initialSocPct(), target, null, null, null, null,
                    CHARGING_STOP_BASIS, drivingMinutes, ASSUMED_AVERAGE_SPEED_KMH, limitations, "NO_EFFICIENCY_DATA");
        }
        BigDecimal energy = distance.km().multiply(efficiency.whPerKm())
                .divide(BigDecimal.valueOf(1000), 3, RoundingMode.HALF_UP);
        BigDecimal arrival = request.initialSocPct().subtract(
                energy.multiply(BigDecimal.valueOf(100)).divide(capacity.kwh(), 2, RoundingMode.HALF_UP));
        boolean chargingNeeded = arrival.compareTo(target) < 0;
        Integer stops = minimumStops(request.initialSocPct(), target, energy, capacity.kwh(),
                vehicle.getMinReserveSocPct(), vehicle.getTargetChargeSocPct(), chargingNeeded);

        return new JourneyEstimateResponse(vehicle.getId(), DataProvenance.ESTIMATED,
                confidence(distance, efficiency), distance, efficiency, capacity, request.initialSocPct(), target,
                energy, arrival, chargingNeeded, stops, CHARGING_STOP_BASIS, drivingMinutes,
                ASSUMED_AVERAGE_SPEED_KMH, limitations, null);
    }

    static JourneyEstimateResponse.Distance distance(JourneyEstimateRequest request) {
        BigDecimal straight = BigDecimal.valueOf(greatCircleKm(
                request.originLatitude().doubleValue(), request.originLongitude().doubleValue(),
                request.destinationLatitude().doubleValue(), request.destinationLongitude().doubleValue()))
                .setScale(3, RoundingMode.HALF_UP);
        if (request.roadDistanceKm() != null) {
            if (request.roadDistanceKm().compareTo(straight.multiply(ROAD_TOLERANCE)) < 0) {
                throw new InvalidRequestException("roadDistanceKm",
                        "cannot be shorter than the straight-line distance of " + straight + " km");
            }
            return new JourneyEstimateResponse.Distance(request.roadDistanceKm().setScale(3, RoundingMode.HALF_UP),
                    "ROAD_DISTANCE_PROVIDED", straight, null);
        }
        return new JourneyEstimateResponse.Distance(straight.multiply(DETOUR_FACTOR).setScale(3, RoundingMode.HALF_UP),
                "STRAIGHT_LINE_WITH_DETOUR_FACTOR", straight, DETOUR_FACTOR);
    }

    /** Haversine great-circle distance. */
    static double greatCircleKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /**
     * The vehicle's own efficiency over the last 90 days when it rests only on measured telemetry covering at least
     * 50 km; otherwise the catalogue figure; {@code null} when neither exists. User-entered and app-estimated
     * readings are not used here, so an estimate is never built on another estimate.
     */
    private JourneyEstimateResponse.EfficiencyUsed efficiency(AuthenticatedUser user, Vehicle vehicle,
            VehicleBatterySpec spec) {
        Instant to = Instant.now();
        BatteryInsightQueries.Aggregates agg = insights.window(user.id(), vehicle.getId(),
                to.minus(Duration.ofDays(OBSERVED_WINDOW_DAYS)), to);
        EnergyEfficiency observed = BatteryInsightService.efficiency(agg, spec.getBaselineEfficiencyWhPerKm());
        if (observed.whPerKm() != null && observed.provenance() == DataProvenance.MEASURED
                && observed.distanceKm().compareTo(MIN_OBSERVED_DISTANCE_KM) >= 0
                && observed.whPerKm().signum() > 0) {
            return new JourneyEstimateResponse.EfficiencyUsed(observed.whPerKm(), "OBSERVED", DataProvenance.MEASURED,
                    observed.distanceKm(), OBSERVED_WINDOW_DAYS);
        }
        if (spec.getBaselineEfficiencyWhPerKm() == null) {
            return null;
        }
        return new JourneyEstimateResponse.EfficiencyUsed(spec.getBaselineEfficiencyWhPerKm(), "CATALOGUE",
                DataProvenance.CATALOGUE, null, OBSERVED_WINDOW_DAYS);
    }

    static Integer minimumStops(BigDecimal initial, BigDecimal target, BigDecimal energy, BigDecimal capacity,
            BigDecimal reserve, BigDecimal chargeTo, boolean chargingNeeded) {
        if (!chargingNeeded) {
            return 0;
        }
        BigDecimal perStopPct = chargeTo.subtract(reserve);
        if (perStopPct.signum() <= 0) {
            return null; // the vehicle's charge target is not above its reserve: no meaningful stop plan
        }
        BigDecimal availableNow = initial.subtract(target).max(BigDecimal.ZERO).multiply(capacity)
                .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        BigDecimal stillNeeded = energy.subtract(availableNow);
        BigDecimal perStop = perStopPct.multiply(capacity).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        return stillNeeded.divide(perStop, 0, RoundingMode.CEILING).max(BigDecimal.ONE).intValueExact();
    }

    private static ConfidenceLevel confidence(JourneyEstimateResponse.Distance distance,
            JourneyEstimateResponse.EfficiencyUsed efficiency) {
        boolean roadKnown = distance.detourFactor() == null;
        boolean observed = "OBSERVED".equals(efficiency.source());
        if (roadKnown && observed) {
            return ConfidenceLevel.HIGH;
        }
        return roadKnown || observed ? ConfidenceLevel.MEDIUM : ConfidenceLevel.LOW;
    }
}
