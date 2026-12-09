package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.CLOCK_SKEW;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.insight.BatteryInsightHistoryResponse;
import com.evora.backend.dto.insight.BatteryInsightsResponse;
import com.evora.backend.dto.insight.DataProvenance;
import com.evora.backend.dto.insight.EnergyEfficiency;
import com.evora.backend.dto.insight.HistoryBucket;
import com.evora.backend.entity.BatteryConsumptionRecord;
import com.evora.backend.entity.UserProfile;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.BatteryConsumptionRecordRepository;
import com.evora.backend.repository.BatteryInsightQueries;
import com.evora.backend.repository.BatteryInsightQueries.Aggregates;
import com.evora.backend.repository.UserProfileRepository;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Battery health and energy insights for one of the caller's vehicles, derived read-only from the stored battery
 * readings and the catalogue spec. Nothing here is persisted.
 * <p>
 * Honesty rules: every figure carries a {@link DataProvenance}; a figure built from several readings takes the
 * weakest provenance among them; state of health is only reported from a reading that contains it; efficiency is
 * withheld rather than guessed when the readings cannot support it.
 */
@Service
@DatabaseBacked
public class BatteryInsightService {

    static final Duration DEFAULT_WINDOW = Duration.ofDays(30);
    static final Duration MAX_WINDOW = Duration.ofDays(366);
    /** Below this distance, a Wh/km figure is dominated by rounding and is withheld. */
    static final BigDecimal MIN_EFFICIENCY_DISTANCE_KM = BigDecimal.ONE;
    static final String NO_READINGS = "NO_ENERGY_AND_DISTANCE_READINGS";
    static final String DISTANCE_BELOW_MINIMUM = "DISTANCE_BELOW_MINIMUM";
    private static final String DEFAULT_TIMEZONE = "Asia/Kolkata";

    private final VehicleRepository vehicles;
    private final VehicleBatterySpecRepository specs;
    private final BatteryConsumptionRecordRepository records;
    private final BatteryInsightQueries queries;
    private final UserProfileRepository profiles;

    public BatteryInsightService(VehicleRepository vehicles, VehicleBatterySpecRepository specs,
            BatteryConsumptionRecordRepository records, BatteryInsightQueries queries,
            UserProfileRepository profiles) {
        this.vehicles = vehicles;
        this.specs = specs;
        this.records = records;
        this.queries = queries;
        this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public BatteryInsightsResponse summary(AuthenticatedUser user, UUID vehicleId, Instant from, Instant to) {
        Vehicle vehicle = ownedVehicle(user, vehicleId);
        Window window = window(from, to);
        VehicleBatterySpec spec = specs.findById(vehicle.getBatterySpecId()).orElse(null);
        BigDecimal catalogue = spec == null ? null : spec.getBaselineEfficiencyWhPerKm();

        BatteryInsightsResponse.SpecReference specRef = spec == null ? null
                : new BatteryInsightsResponse.SpecReference(spec.getId(), spec.getUsableCapacityKwh(), catalogue,
                        DataProvenance.CATALOGUE);
        BatteryInsightsResponse.Reading latest = records
                .findFirstByUserIdAndVehicleIdOrderByRecordedAtDesc(user.id(), vehicleId)
                .map(BatteryInsightService::reading)
                .orElse(null);
        BatteryInsightsResponse.StateOfHealth soh = records
                .findFirstByUserIdAndVehicleIdAndSohPctIsNotNullOrderByRecordedAtDesc(user.id(), vehicleId)
                .map(BatteryInsightService::stateOfHealth)
                .orElse(null);

        Aggregates agg = queries.window(user.id(), vehicleId, window.from(), window.to());
        BatteryInsightsResponse.WindowSummary summary = new BatteryInsightsResponse.WindowSummary(
                agg.readingCount(),
                queries.countBySource(user.id(), vehicleId, window.from(), window.to()),
                agg.minSocPct(), agg.maxSocPct(), scale(agg.avgSocPct(), 2),
                efficiency(agg, catalogue));
        return new BatteryInsightsResponse(vehicleId, window.from(), window.to(), specRef, latest, soh, summary);
    }

    @Transactional(readOnly = true)
    public BatteryInsightHistoryResponse history(AuthenticatedUser user, UUID vehicleId, Instant from, Instant to,
            HistoryBucket bucket) {
        Vehicle vehicle = ownedVehicle(user, vehicleId);
        Window window = window(from, to);
        HistoryBucket size = bucket == null ? HistoryBucket.DAY : bucket;
        String zone = timezone(user);
        BigDecimal catalogue = specs.findById(vehicle.getBatterySpecId())
                .map(VehicleBatterySpec::getBaselineEfficiencyWhPerKm)
                .orElse(null);
        List<BatteryInsightHistoryResponse.Bucket> buckets = queries
                .buckets(user.id(), vehicleId, window.from(), window.to(), size.sqlUnit(), zone).stream()
                .map(row -> new BatteryInsightHistoryResponse.Bucket(
                        row.bucketStart(),
                        row.aggregates().readingCount(),
                        row.aggregates().minSocPct(),
                        row.aggregates().maxSocPct(),
                        scale(row.aggregates().avgSocPct(), 2),
                        efficiency(row.aggregates(), catalogue),
                        row.latestSohPct()))
                .toList();
        return new BatteryInsightHistoryResponse(vehicleId, window.from(), window.to(), size, zone, buckets);
    }

    static EnergyEfficiency efficiency(Aggregates agg, BigDecimal catalogue) {
        BigDecimal distance = agg.efficiencyDistanceKm();
        BigDecimal energy = agg.efficiencyEnergyKwh();
        if (agg.efficiencyReadings() == 0) {
            return new EnergyEfficiency(null, null, 0, distance, energy, null, EnergyEfficiency.BASIS, NO_READINGS);
        }
        if (distance.compareTo(MIN_EFFICIENCY_DISTANCE_KM) < 0) {
            return new EnergyEfficiency(null, null, agg.efficiencyReadings(), distance, energy, null,
                    EnergyEfficiency.BASIS, DISTANCE_BELOW_MINIMUM);
        }
        BigDecimal whPerKm = energy.multiply(BigDecimal.valueOf(1000)).divide(distance, 1, RoundingMode.HALF_UP);
        BigDecimal vsCatalogue = catalogue == null || catalogue.signum() == 0 ? null
                : whPerKm.subtract(catalogue).multiply(BigDecimal.valueOf(100))
                        .divide(catalogue, 1, RoundingMode.HALF_UP);
        return new EnergyEfficiency(whPerKm,
                DataProvenance.weakest(agg.efficiencyEstimated(), agg.efficiencyUserEntered()),
                agg.efficiencyReadings(), distance, energy, vsCatalogue, EnergyEfficiency.BASIS, null);
    }

    private Vehicle ownedVehicle(AuthenticatedUser user, UUID vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, user.id())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle"));
    }

    /** {@code [from, to)}, defaulting to the 30 days before now; at most 366 days long. */
    static Window window(Instant from, Instant to) {
        Instant end = to != null ? to : Instant.now().plus(CLOCK_SKEW);
        Instant start = from != null ? from : end.minus(DEFAULT_WINDOW);
        if (!start.isBefore(end)) {
            throw new InvalidRequestException("to", "must be after from");
        }
        if (Duration.between(start, end).compareTo(MAX_WINDOW) > 0) {
            throw new InvalidRequestException("from", "the window can be at most 366 days long");
        }
        return new Window(start, end);
    }

    /** The profile's zone, or the profile default when the caller has no profile row yet. */
    private String timezone(AuthenticatedUser user) {
        String zone = profiles.findById(user.id()).map(UserProfile::getTimezone).orElse(DEFAULT_TIMEZONE);
        // The profile service only stores ids from this set; re-check so a bad value can never reach SQL.
        return ZoneId.getAvailableZoneIds().contains(zone) ? zone : DEFAULT_TIMEZONE;
    }

    private static BatteryInsightsResponse.Reading reading(BatteryConsumptionRecord r) {
        return new BatteryInsightsResponse.Reading(r.getId(), r.getRecordedAt(), r.getSocPct(), r.getDataSource(),
                DataProvenance.of(r.getDataSource()));
    }

    private static BatteryInsightsResponse.StateOfHealth stateOfHealth(BatteryConsumptionRecord r) {
        return new BatteryInsightsResponse.StateOfHealth(r.getId(), r.getRecordedAt(), r.getSohPct(),
                r.getDataSource(), DataProvenance.of(r.getDataSource()));
    }

    private static BigDecimal scale(BigDecimal value, int digits) {
        return value == null ? null : value.setScale(digits, RoundingMode.HALF_UP);
    }

    record Window(Instant from, Instant to) {
    }
}
