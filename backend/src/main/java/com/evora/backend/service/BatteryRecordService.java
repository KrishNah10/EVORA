package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.CLOCK_SKEW;
import static com.evora.backend.service.RequestValues.coordinate;
import static com.evora.backend.service.RequestValues.observed;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.battery.BatteryRecordBatchResponse;
import com.evora.backend.dto.battery.BatteryRecordInput;
import com.evora.backend.dto.battery.BatteryRecordPageResponse;
import com.evora.backend.dto.battery.BatteryRecordResponse;
import com.evora.backend.dto.battery.CreateBatteryRecordsRequest;
import com.evora.backend.entity.BatteryConsumptionRecord;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.BatteryConsumptionRecordRepository;
import com.evora.backend.repository.JourneyRepository;
import com.evora.backend.repository.JourneyRouteRepository;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The battery time series of the authenticated user's vehicles: state of charge and health, range, odometer and
 * consumption, uploaded in batches as the client syncs.
 * <p>
 * Readings are observations, so they are append-only: there is no update or delete (the table has no tombstone
 * column), and deleting the vehicle removes them. Re-uploading a stored id is a no-op that returns the stored
 * reading, which makes interrupted uploads safe to retry.
 */
@Service
@DatabaseBacked
public class BatteryRecordService {

    private static final String RECORD = "Battery record";
    static final int DEFAULT_LIMIT = 500;
    static final int MAX_LIMIT = 2000;
    static final Duration DEFAULT_WINDOW = Duration.ofDays(7);

    private final BatteryConsumptionRecordRepository records;
    private final VehicleRepository vehicles;
    private final JourneyRepository journeys;
    private final JourneyRouteRepository routes;
    private final UserSyncStateRepository syncStates;

    public BatteryRecordService(BatteryConsumptionRecordRepository records, VehicleRepository vehicles,
            JourneyRepository journeys, JourneyRouteRepository routes, UserSyncStateRepository syncStates) {
        this.records = records;
        this.vehicles = vehicles;
        this.journeys = journeys;
        this.routes = routes;
        this.syncStates = syncStates;
    }

    /** Stores the batch atomically; returns every reading of the batch, in request order. */
    @Transactional
    public BatteryRecordBatchResponse create(AuthenticatedUser user, CreateBatteryRecordsRequest request) {
        syncStates.lockForUpdate(user.id());
        List<BatteryRecordInput> inputs = request.records();
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < inputs.size(); i++) {
            UUID id = inputs.get(i).id();
            if (id != null && !ids.add(id)) {
                throw new InvalidRequestException(field(i, "id"), "is repeated in this request");
            }
        }
        Map<UUID, BatteryConsumptionRecord> stored = ids.isEmpty() ? Map.of()
                : records.findAllByUserIdAndIdIn(user.id(), ids).stream()
                        .collect(Collectors.toMap(BatteryConsumptionRecord::getId, Function.identity()));

        Ownership owns = new Ownership(user);
        List<BatteryConsumptionRecord> batch = new ArrayList<>(inputs.size());
        List<BatteryConsumptionRecord> fresh = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            BatteryRecordInput input = inputs.get(i);
            BatteryConsumptionRecord existing = input.id() == null ? null : stored.get(input.id());
            if (existing != null) {
                batch.add(existing);
                continue;
            }
            BatteryConsumptionRecord record = build(user, input, i, owns);
            batch.add(record);
            fresh.add(record);
        }
        records.saveAllAndFlush(fresh);
        return new BatteryRecordBatchResponse(batch.stream().map(BatteryRecordResponse::from).toList(), fresh.size());
    }

    /**
     * Readings of one vehicle in {@code [from, to)} (the last 7 days by default), or all
     * readings of one journey; oldest first, at most {@code limit}. Someone else's vehicle or journey simply has
     * no readings.
     */
    @Transactional(readOnly = true)
    public BatteryRecordPageResponse list(AuthenticatedUser user, UUID vehicleId, UUID journeyId,
            Instant from, Instant to, Integer limit) {
        if ((vehicleId == null) == (journeyId == null)) {
            throw new InvalidRequestException("vehicleId", "give exactly one of vehicleId and journeyId");
        }
        int max = limit == null ? DEFAULT_LIMIT : limit;
        if (max < 1 || max > MAX_LIMIT) {
            throw new InvalidRequestException("limit", "must be between 1 and " + MAX_LIMIT);
        }
        List<BatteryConsumptionRecord> found;
        if (journeyId != null) {
            if (from != null || to != null) {
                throw new InvalidRequestException(from != null ? "from" : "to", "applies only with vehicleId");
            }
            found = records.findJourneyReadings(user.id(), journeyId, Limit.of(max + 1));
        } else {
            Instant end = to != null ? to : Instant.now().plus(CLOCK_SKEW);
            Instant start = from != null ? from : end.minus(DEFAULT_WINDOW);
            if (!start.isBefore(end)) {
                throw new InvalidRequestException("to", "must be after from");
            }
            found = records.findVehicleWindow(user.id(), vehicleId, start, end, Limit.of(max + 1));
        }
        // One extra row tells us whether the result was cut off.
        boolean truncated = found.size() > max;
        List<BatteryConsumptionRecord> page = truncated ? found.subList(0, max) : found;
        return new BatteryRecordPageResponse(page.stream().map(BatteryRecordResponse::from).toList(), truncated);
    }

    /** The most recent reading of one of the caller's vehicles: its last known state of charge. */
    @Transactional(readOnly = true)
    public BatteryRecordResponse latest(AuthenticatedUser user, UUID vehicleId) {
        return BatteryRecordResponse.from(records.findFirstByUserIdAndVehicleIdOrderByRecordedAtDesc(user.id(), vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException(RECORD)));
    }

    @Transactional(readOnly = true)
    public BatteryRecordResponse get(AuthenticatedUser user, UUID recordId) {
        return BatteryRecordResponse.from(records.findByIdAndUserId(recordId, user.id())
                .orElseThrow(() -> new ResourceNotFoundException(RECORD)));
    }

    private static BatteryConsumptionRecord build(AuthenticatedUser user, BatteryRecordInput input, int index,
            Ownership owns) {
        if (!owns.vehicle(input.vehicleId())) {
            throw new InvalidRequestException(field(index, "vehicleId"), "does not reference one of your vehicles");
        }
        if (input.journeyId() != null && !owns.journey(input.journeyId())) {
            throw new InvalidRequestException(field(index, "journeyId"), "does not reference one of your journeys");
        }
        if (input.journeyRouteId() != null) {
            if (input.journeyId() == null) {
                throw new InvalidRequestException(field(index, "journeyRouteId"), "requires journeyId");
            }
            if (!owns.route(input.journeyId(), input.journeyRouteId())) {
                throw new InvalidRequestException(field(index, "journeyRouteId"),
                        "does not reference a route of the journey");
            }
        }
        if ((input.latitude() == null) != (input.longitude() == null)) {
            throw new InvalidRequestException(field(index, input.latitude() == null ? "latitude" : "longitude"),
                    "latitude and longitude must be given together");
        }
        BatteryConsumptionRecord record = new BatteryConsumptionRecord(
                input.id() != null ? input.id() : UUID.randomUUID());
        record.setUserId(user.id());
        record.setVehicleId(input.vehicleId());
        record.setJourneyId(input.journeyId());
        record.setJourneyRouteId(input.journeyRouteId());
        record.setRecordedAt(observed(field(index, "recordedAt"), input.recordedAt()));
        record.setDataSource(input.dataSource());
        record.setSocPct(input.socPct());
        record.setSohPct(input.sohPct());
        record.setEstimatedRemainingRangeKm(input.estimatedRemainingRangeKm());
        record.setOdometerKm(input.odometerKm());
        record.setDistanceDeltaKm(input.distanceDeltaKm());
        record.setEnergyConsumedKwh(input.energyConsumedKwh());
        record.setAvgConsumptionWhPerKm(input.avgConsumptionWhPerKm());
        record.setBatteryTempCelsius(input.batteryTempCelsius());
        record.setAmbientTempCelsius(input.ambientTempCelsius());
        record.setLatitude(coordinate(input.latitude()));
        record.setLongitude(coordinate(input.longitude()));
        record.setClientUpdatedAt(input.clientUpdatedAt());
        return record;
    }

    /** Field path in the same form Bean Validation reports, e.g. {@code records[3].socPct}. */
    private static String field(int index, String name) {
        return "records[" + index + "]." + name;
    }

    /** Per-batch ownership checks, each id looked up once however many readings reference it. */
    private final class Ownership {

        private final AuthenticatedUser user;
        private final Map<UUID, Boolean> vehicleChecks = new HashMap<>();
        private final Map<UUID, Boolean> journeyChecks = new HashMap<>();
        private final Map<List<UUID>, Boolean> routeChecks = new HashMap<>();

        Ownership(AuthenticatedUser user) {
            this.user = user;
        }

        boolean vehicle(UUID vehicleId) {
            return vehicleChecks.computeIfAbsent(vehicleId,
                    id -> vehicles.findByIdAndUserIdAndDeletedAtIsNull(id, user.id()).isPresent());
        }

        boolean journey(UUID journeyId) {
            return journeyChecks.computeIfAbsent(journeyId,
                    id -> journeys.findByIdAndUserIdAndDeletedAtIsNull(id, user.id()).isPresent());
        }

        boolean route(UUID journeyId, UUID routeId) {
            return routeChecks.computeIfAbsent(List.of(journeyId, routeId),
                    key -> routes.findOwnedById(user.id(), journeyId, routeId).isPresent());
        }
    }
}
