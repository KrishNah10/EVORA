package com.evora.backend.service;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.battery.BatteryRecordResponse;
import com.evora.backend.dto.journey.JourneyResponse;
import com.evora.backend.dto.journey.JourneyRouteResponse;
import com.evora.backend.dto.profile.ProfileResponse;
import com.evora.backend.dto.session.ChargingSessionResponse;
import com.evora.backend.dto.sync.SyncChangeItemResponse;
import com.evora.backend.dto.sync.SyncChangesResponse;
import com.evora.backend.dto.vehicle.VehicleResponse;
import com.evora.backend.entity.BatteryConsumptionRecord;
import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.Journey;
import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.SyncChangeLog;
import com.evora.backend.entity.UserProfile;
import com.evora.backend.entity.UserSyncState;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.enums.SyncEntityType;
import com.evora.backend.entity.enums.SyncOperation;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.repository.BatteryConsumptionRecordRepository;
import com.evora.backend.repository.ChargingSessionRepository;
import com.evora.backend.repository.JourneyRepository;
import com.evora.backend.repository.JourneyRouteRepository;
import com.evora.backend.repository.SyncChangeLogRepository;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.util.ArrayList;
import java.util.EnumMap;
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
 * Owner-scoped incremental synchronization feed backed by durable per-user {@code change_seq}
 * cursors ({@code evora.user_sync_state} and {@code evora.sync_change_log}).
 */
@Service
@DatabaseBacked
public class SyncService {

    static final int DEFAULT_LIMIT = 100;
    static final int MAX_LIMIT = 500;
    static final String REASON_CURSOR_AHEAD = "CURSOR_AHEAD_OF_SERVER";
    static final String REASON_HISTORY_COMPACTED = "HISTORY_COMPACTED";

    private final UserProfileService profiles;
    private final UserSyncStateRepository syncStates;
    private final SyncChangeLogRepository changeLogs;
    private final VehicleRepository vehicles;
    private final JourneyRepository journeys;
    private final JourneyRouteRepository routes;
    private final ChargingSessionRepository sessions;
    private final BatteryConsumptionRecordRepository readings;

    public SyncService(
            UserProfileService profiles,
            UserSyncStateRepository syncStates,
            SyncChangeLogRepository changeLogs,
            VehicleRepository vehicles,
            JourneyRepository journeys,
            JourneyRouteRepository routes,
            ChargingSessionRepository sessions,
            BatteryConsumptionRecordRepository readings) {
        this.profiles = profiles;
        this.syncStates = syncStates;
        this.changeLogs = changeLogs;
        this.vehicles = vehicles;
        this.journeys = journeys;
        this.routes = routes;
        this.sessions = sessions;
        this.readings = readings;
    }

    @Transactional
    public SyncChangesResponse pullChanges(AuthenticatedUser user, long cursor, int limit) {
        if (cursor < 0) {
            throw new InvalidRequestException("cursor", "must be 0 or greater");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidRequestException("limit", "must be between 1 and " + MAX_LIMIT);
        }

        UserProfile profile = profiles.ensureProfile(user);
        UserSyncState state = syncStates.findByUserId(user.id()).orElseThrow();
        long latestCursor = state.getLastChangeSeq();
        long minAvailableCursor = state.getMinAvailableChangeSeq();

        if (cursor > latestCursor) {
            return new SyncChangesResponse(
                    cursor, 0L, latestCursor, minAvailableCursor, false, true, REASON_CURSOR_AHEAD, List.of());
        }
        if (cursor > 0 && cursor < (minAvailableCursor - 1)) {
            return new SyncChangesResponse(
                    cursor, 0L, latestCursor, minAvailableCursor, false, true, REASON_HISTORY_COMPACTED, List.of());
        }

        List<SyncChangeLog> fetched = changeLogs.findChangesAfter(user.id(), cursor, Limit.of(limit + 1));
        boolean hasMore = fetched.size() > limit;
        List<SyncChangeLog> page = hasMore ? fetched.subList(0, limit) : fetched;
        long nextCursor = page.isEmpty() ? cursor : page.getLast().getChangeSeq();
        List<SyncChangeItemResponse> items = hydrate(user.id(), profile, page);
        return new SyncChangesResponse(
                cursor, nextCursor, latestCursor, minAvailableCursor, hasMore, false, null, items);
    }

    private List<SyncChangeItemResponse> hydrate(UUID userId, UserProfile profile, List<SyncChangeLog> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        Map<SyncEntityType, Set<UUID>> idsByType = new EnumMap<>(SyncEntityType.class);
        for (SyncChangeLog entry : page) {
            if (entry.getOperation() == SyncOperation.UPSERT) {
                idsByType.computeIfAbsent(entry.getEntityType(), ignored -> new HashSet<>()).add(entry.getEntityId());
            }
        }

        Set<UUID> vehicleIds = new HashSet<>(idsByType.getOrDefault(SyncEntityType.VEHICLE, Set.of()));
        Map<UUID, Journey> journeyMap = mapById(
                idsByType.get(SyncEntityType.JOURNEY),
                ids -> journeys.findAllByUserIdAndIdIn(userId, ids),
                Journey::getId);
        journeyMap.values().forEach(j -> vehicleIds.add(j.getVehicleId()));

        Map<UUID, Vehicle> vehicleMap = mapById(
                vehicleIds,
                ids -> vehicles.findAllByUserIdAndIdIn(userId, ids),
                Vehicle::getId);
        Map<UUID, JourneyRoute> routeMap = mapById(
                idsByType.get(SyncEntityType.JOURNEY_ROUTE),
                ids -> routes.findAllOwnedByIdIn(userId, ids),
                JourneyRoute::getId);
        Map<UUID, ChargingSession> sessionMap = mapById(
                idsByType.get(SyncEntityType.CHARGING_SESSION),
                ids -> sessions.findAllByUserIdAndIdIn(userId, ids),
                ChargingSession::getId);
        Map<UUID, BatteryConsumptionRecord> readingMap = mapById(
                idsByType.get(SyncEntityType.BATTERY_RECORD),
                ids -> readings.findAllByUserIdAndIdIn(userId, ids),
                BatteryConsumptionRecord::getId);

        List<SyncChangeItemResponse> items = new ArrayList<>(page.size());
        for (SyncChangeLog entry : page) {
            items.add(toItem(entry, profile, vehicleMap, journeyMap, routeMap, sessionMap, readingMap));
        }
        return items;
    }

    private static SyncChangeItemResponse toItem(
            SyncChangeLog entry,
            UserProfile profile,
            Map<UUID, Vehicle> vehicleMap,
            Map<UUID, Journey> journeyMap,
            Map<UUID, JourneyRoute> routeMap,
            Map<UUID, ChargingSession> sessionMap,
            Map<UUID, BatteryConsumptionRecord> readingMap) {
        if (entry.getOperation() == SyncOperation.DELETE) {
            return new SyncChangeItemResponse(
                    entry.getChangeSeq(), entry.getEntityType(), entry.getEntityId(), entry.getParentId(),
                    SyncOperation.DELETE, entry.getSyncVersion(), true, entry.getDeletedAt(), entry.getOccurredAt(),
                    null, null, null, null, null, null);
        }

        ProfileResponse profileDto = null;
        VehicleResponse vehicleDto = null;
        JourneyResponse journeyDto = null;
        JourneyRouteResponse routeDto = null;
        ChargingSessionResponse sessionDto = null;
        BatteryRecordResponse readingDto = null;
        boolean found = true;

        switch (entry.getEntityType()) {
            case USER_PROFILE -> profileDto = ProfileResponse.from(profile);
            case VEHICLE -> {
                Vehicle v = vehicleMap.get(entry.getEntityId());
                found = v != null;
                if (v != null) {
                    vehicleDto = VehicleResponse.from(v);
                }
            }
            case JOURNEY -> {
                Journey j = journeyMap.get(entry.getEntityId());
                found = j != null;
                if (j != null) {
                    journeyDto = JourneyResponse.from(j, vehicleMap.get(j.getVehicleId()));
                }
            }
            case JOURNEY_ROUTE -> {
                JourneyRoute r = routeMap.get(entry.getEntityId());
                found = r != null;
                if (r != null) {
                    routeDto = JourneyRouteResponse.from(r);
                }
            }
            case CHARGING_SESSION -> {
                ChargingSession s = sessionMap.get(entry.getEntityId());
                found = s != null;
                if (s != null) {
                    sessionDto = ChargingSessionResponse.from(s);
                }
            }
            case BATTERY_RECORD -> {
                BatteryConsumptionRecord b = readingMap.get(entry.getEntityId());
                found = b != null;
                if (b != null) {
                    readingDto = BatteryRecordResponse.from(b);
                }
            }
        }

        return new SyncChangeItemResponse(
                entry.getChangeSeq(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getParentId(),
                found ? entry.getOperation() : SyncOperation.DELETE,
                entry.getSyncVersion(),
                !found || entry.isDeleted(),
                entry.getDeletedAt(),
                entry.getOccurredAt(),
                profileDto,
                vehicleDto,
                journeyDto,
                routeDto,
                sessionDto,
                readingDto);
    }

    private static <E> Map<UUID, E> mapById(
            Set<UUID> ids, Function<Set<UUID>, List<E>> loader, Function<E, UUID> idExtractor) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return loader.apply(ids).stream().collect(Collectors.toMap(idExtractor, Function.identity()));
    }
}
