package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.blankToNull;
import static com.evora.backend.service.RequestValues.checkSyncVersion;
import static com.evora.backend.service.RequestValues.coordinate;
import static com.evora.backend.service.RequestValues.now;
import static com.evora.backend.service.RequestValues.observed;
import static com.evora.backend.service.RequestValues.requireExpectedSyncVersion;
import static com.evora.backend.service.RequestValues.resolveIdempotentReplay;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.journey.CreateJourneyRequest;
import com.evora.backend.dto.journey.CreateJourneyRouteRequest;
import com.evora.backend.dto.journey.JourneyResponse;
import com.evora.backend.dto.journey.JourneyRouteResponse;
import com.evora.backend.dto.journey.UpdateJourneyRequest;
import com.evora.backend.entity.Journey;
import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.enums.ConfidenceLevel;
import com.evora.backend.entity.enums.JourneyStatus;
import com.evora.backend.entity.enums.SocSource;
import com.evora.backend.exception.IdempotencyConflictException;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.JourneyRepository;
import com.evora.backend.repository.JourneyRouteRepository;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Journeys and their route snapshots, owned by the authenticated user. Another user's journey is reported
 * exactly like a missing one (404), and a journey can only use one of the caller's own vehicles.
 * <p>
 * Every mutation increments {@code sync_version}; conflict resolution belongs to the Phase 4 sync protocol.
 */
@Service
@DatabaseBacked
public class JourneyService {

    private static final String JOURNEY = "Journey";
    private static final String ROUTE = "Journey route";

    /** Allowed status transitions. {@code COMPLETED} and {@code CANCELLED} are final. */
    private static final Map<JourneyStatus, Set<JourneyStatus>> TRANSITIONS = Map.of(
            JourneyStatus.PLANNED, EnumSet.of(JourneyStatus.ACTIVE, JourneyStatus.CANCELLED),
            JourneyStatus.ACTIVE, EnumSet.of(JourneyStatus.PAUSED, JourneyStatus.COMPLETED,
                    JourneyStatus.CANCELLED, JourneyStatus.RECOVERED_OFFLINE),
            JourneyStatus.PAUSED, EnumSet.of(JourneyStatus.ACTIVE, JourneyStatus.COMPLETED,
                    JourneyStatus.CANCELLED, JourneyStatus.RECOVERED_OFFLINE),
            JourneyStatus.RECOVERED_OFFLINE, EnumSet.of(JourneyStatus.ACTIVE, JourneyStatus.PAUSED,
                    JourneyStatus.COMPLETED, JourneyStatus.CANCELLED),
            JourneyStatus.COMPLETED, EnumSet.noneOf(JourneyStatus.class),
            JourneyStatus.CANCELLED, EnumSet.noneOf(JourneyStatus.class));

    private final JourneyRepository journeys;
    private final JourneyRouteRepository routes;
    private final VehicleRepository vehicles;
    private final UserSyncStateRepository syncStates;

    public JourneyService(
            JourneyRepository journeys,
            JourneyRouteRepository routes,
            VehicleRepository vehicles,
            UserSyncStateRepository syncStates) {
        this.journeys = journeys;
        this.routes = routes;
        this.vehicles = vehicles;
        this.syncStates = syncStates;
    }

    @Transactional(readOnly = true)
    public List<JourneyResponse> list(AuthenticatedUser user) {
        List<Journey> found = journeys.findAllByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(user.id());
        if (found.isEmpty()) {
            return List.of();
        }
        Set<UUID> vehicleIds = found.stream().map(Journey::getVehicleId).collect(Collectors.toSet());
        Map<UUID, Vehicle> vehicleMap = vehicles.findAllByUserIdAndIdIn(user.id(), vehicleIds).stream()
                .collect(Collectors.toMap(Vehicle::getId, Function.identity()));
        return found.stream()
                .map(j -> JourneyResponse.from(j, vehicleMap.get(j.getVehicleId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public JourneyResponse get(AuthenticatedUser user, UUID journeyId) {
        Journey journey = owned(user, journeyId);
        return JourneyResponse.from(journey, vehicleForResponse(user, journey));
    }

    @Transactional
    public IdempotentResult<JourneyResponse> create(AuthenticatedUser user, CreateJourneyRequest request) {
        syncStates.lockForUpdate(user.id());
        UUID id = request.id() != null ? request.id() : UUID.randomUUID();
        String payloadHash = IdempotencyHashing.forJourney(id, request);
        if (request.id() != null) {
            syncStates.lockCreateId(id);
            Optional<IdempotentResult<JourneyResponse>> replay = resolveIdempotentReplay(
                    journeys.findByIdAndUserId(id, user.id()),
                    Journey::isDeleted,
                    Journey::getCreatePayloadHash,
                    payloadHash,
                    () -> journeys.existsById(id),
                    existing -> JourneyResponse.from(existing, vehicleForResponse(user, existing)));
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        Vehicle vehicle = ownedVehicle(user, request.vehicleId());
        Journey journey = new Journey(id);
        journey.setUserId(user.id());
        journey.setVehicleId(vehicle.getId());
        journey.setTitle(blankToNull(request.title()));
        journey.setOriginName(request.originName().strip());
        journey.setOriginLatitude(coordinate(request.originLatitude()));
        journey.setOriginLongitude(coordinate(request.originLongitude()));
        journey.setDestinationName(request.destinationName().strip());
        journey.setDestinationLatitude(coordinate(request.destinationLatitude()));
        journey.setDestinationLongitude(coordinate(request.destinationLongitude()));
        journey.setInitialSocPct(request.initialSocPct());
        journey.setInitialSocSource(request.initialSocSource() != null ? request.initialSocSource() : SocSource.MANUAL);
        journey.setTargetArrivalSocPct(request.targetArrivalSocPct() != null
                ? request.targetArrivalSocPct() : vehicle.getMinReserveSocPct());
        journey.setPlannedDepartureAt(request.plannedDepartureAt());
        journey.setOfflineCreated(Boolean.TRUE.equals(request.offlineCreated()));
        journey.setClientUpdatedAt(request.clientUpdatedAt());
        journey.setCreatePayloadHash(payloadHash);
        return IdempotentResult.created(JourneyResponse.from(journeys.saveAndFlush(journey), vehicle));
    }

    @Transactional
    public JourneyResponse update(AuthenticatedUser user, UUID journeyId, UpdateJourneyRequest request) {
        long expectedVersion = requireExpectedSyncVersion(request.expectedSyncVersion());
        syncStates.lockForUpdate(user.id());
        Journey journey = owned(user, journeyId);
        checkSyncVersion("JOURNEY", expectedVersion, journey.getSyncVersion(),
                () -> JourneyResponse.from(journey, vehicleForResponse(user, journey)));
        if (request.title() != null) {
            journey.setTitle(blankToNull(request.title()));
        }
        applyPlanChanges(user, journey, request);
        if (request.actualStartedAt() != null) {
            journey.setActualStartedAt(observed("actualStartedAt", request.actualStartedAt()));
        }
        if (request.actualCompletedAt() != null) {
            journey.setActualCompletedAt(observed("actualCompletedAt", request.actualCompletedAt()));
        }
        if (request.journeyStatus() != null && request.journeyStatus() != journey.getJourneyStatus()) {
            transition(journey, request.journeyStatus());
        }
        Instant started = journey.getActualStartedAt();
        Instant completed = journey.getActualCompletedAt();
        if (started != null && completed != null && completed.isBefore(started)) {
            throw new InvalidRequestException("actualCompletedAt", "must not be before actualStartedAt");
        }
        if (request.clientUpdatedAt() != null) {
            journey.setClientUpdatedAt(request.clientUpdatedAt());
        }
        journey.setSyncVersion(journey.getSyncVersion() + 1);
        Journey saved = journeys.saveAndFlush(journey);
        return JourneyResponse.from(saved, vehicleForResponse(user, saved));
    }

    /** Soft delete: the row becomes a tombstone so offline clients can learn about the deletion. */
    @Transactional
    public void delete(AuthenticatedUser user, UUID journeyId, Long expectedSyncVersion) {
        long expectedVersion = requireExpectedSyncVersion(expectedSyncVersion);
        syncStates.lockForUpdate(user.id());
        Journey journey = owned(user, journeyId);
        checkSyncVersion("JOURNEY", expectedVersion, journey.getSyncVersion(),
                () -> JourneyResponse.from(journey, vehicleForResponse(user, journey)));
        journey.setDeletedAt(now());
        journey.setSyncVersion(journey.getSyncVersion() + 1);
        journeys.saveAndFlush(journey);
    }

    @Transactional(readOnly = true)
    public List<JourneyRouteResponse> listRoutes(AuthenticatedUser user, UUID journeyId) {
        owned(user, journeyId);
        return routes.findAllOwnedByJourney(user.id(), journeyId).stream()
                .map(JourneyRouteResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public JourneyRouteResponse getRoute(AuthenticatedUser user, UUID journeyId, UUID routeId) {
        return JourneyRouteResponse.from(routes.findOwnedById(user.id(), journeyId, routeId)
                .orElseThrow(() -> new ResourceNotFoundException(ROUTE)));
    }

    @Transactional
    public IdempotentResult<JourneyRouteResponse> createRoute(
            AuthenticatedUser user, UUID journeyId, CreateJourneyRouteRequest request) {
        syncStates.lockForUpdate(user.id());
        Journey journey = owned(user, journeyId);
        String validatedWaypoints = WaypointValidator.validateAndSerialize(request.waypointsSummary());
        UUID id = request.id() != null ? request.id() : UUID.randomUUID();
        String payloadHash = IdempotencyHashing.forJourneyRoute(id, journeyId, request);
        if (request.id() != null) {
            syncStates.lockCreateId(id);
            Optional<JourneyRoute> ownedExisting = routes.findOwnedAnyStateById(user.id(), id);
            if (ownedExisting.isPresent() && !ownedExisting.get().getJourneyId().equals(journeyId)) {
                throw new IdempotencyConflictException();
            }
            Optional<IdempotentResult<JourneyRouteResponse>> replay = resolveIdempotentReplay(
                    ownedExisting,
                    JourneyRoute::isDeleted,
                    JourneyRoute::getCreatePayloadHash,
                    payloadHash,
                    () -> routes.existsById(id),
                    JourneyRouteResponse::from);
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        requireOpen(journey);
        JourneyRoute route = new JourneyRoute(id);
        route.setJourneyId(journey.getId());
        route.setRouteVersion(routes.findMaxOwnedRouteVersion(user.id(), journey.getId()) + 1);
        route.setRouteSource(request.routeSource());
        route.setTotalDistanceKm(request.totalDistanceKm());
        route.setEstimatedDurationMinutes(request.estimatedDurationMinutes());
        route.setEstimatedEnergyKwh(request.estimatedEnergyKwh());
        route.setEstimatedArrivalSocPct(request.estimatedArrivalSocPct());
        route.setPredictedChargingStops(request.predictedChargingStops() != null ? request.predictedChargingStops() : 0);
        route.setEncodedPolyline(blankToNull(request.encodedPolyline()));
        route.setWaypointsSummaryJson(validatedWaypoints);
        route.setConfidenceLevel(request.confidenceLevel() != null ? request.confidenceLevel() : ConfidenceLevel.MEDIUM);
        route.setClientUpdatedAt(request.clientUpdatedAt());
        route.setCreatePayloadHash(payloadHash);

        boolean hasSelected = routes.findSelectedOwnedByJourney(user.id(), journey.getId()).isPresent();
        if (Boolean.TRUE.equals(request.selected()) || !hasSelected) {
            clearSelected(user, journey.getId());
            route.setSelected(true);
        }
        return IdempotentResult.created(JourneyRouteResponse.from(routes.saveAndFlush(route)));
    }

    @Transactional
    public JourneyRouteResponse selectRoute(AuthenticatedUser user, UUID journeyId, UUID routeId) {
        syncStates.lockForUpdate(user.id());
        Journey journey = owned(user, journeyId);
        requireOpen(journey);
        JourneyRoute route = routes.findOwnedById(user.id(), journeyId, routeId)
                .orElseThrow(() -> new ResourceNotFoundException(ROUTE));
        if (!route.isSelected()) {
            clearSelected(user, journeyId);
            route.setSelected(true);
            route.setSyncVersion(route.getSyncVersion() + 1);
            route = routes.saveAndFlush(route);
        }
        return JourneyRouteResponse.from(route);
    }

    private void applyPlanChanges(AuthenticatedUser user, Journey journey, UpdateJourneyRequest request) {
        if (request.vehicleId() != null) {
            requirePlanned(journey, "vehicleId");
            journey.setVehicleId(ownedVehicle(user, request.vehicleId()).getId());
        }
        if (request.originName() != null) {
            requirePlanned(journey, "originName");
            journey.setOriginName(request.originName().strip());
        }
        if (request.originLatitude() != null) {
            requirePlanned(journey, "originLatitude");
            journey.setOriginLatitude(coordinate(request.originLatitude()));
        }
        if (request.originLongitude() != null) {
            requirePlanned(journey, "originLongitude");
            journey.setOriginLongitude(coordinate(request.originLongitude()));
        }
        if (request.destinationName() != null) {
            requirePlanned(journey, "destinationName");
            journey.setDestinationName(request.destinationName().strip());
        }
        if (request.destinationLatitude() != null) {
            requirePlanned(journey, "destinationLatitude");
            journey.setDestinationLatitude(coordinate(request.destinationLatitude()));
        }
        if (request.destinationLongitude() != null) {
            requirePlanned(journey, "destinationLongitude");
            journey.setDestinationLongitude(coordinate(request.destinationLongitude()));
        }
        if (request.initialSocPct() != null) {
            requirePlanned(journey, "initialSocPct");
            journey.setInitialSocPct(request.initialSocPct());
        }
        if (request.initialSocSource() != null) {
            requirePlanned(journey, "initialSocSource");
            journey.setInitialSocSource(request.initialSocSource());
        }
        if (request.targetArrivalSocPct() != null) {
            requirePlanned(journey, "targetArrivalSocPct");
            journey.setTargetArrivalSocPct(request.targetArrivalSocPct());
        }
        if (request.plannedDepartureAt() != null) {
            requirePlanned(journey, "plannedDepartureAt");
            journey.setPlannedDepartureAt(request.plannedDepartureAt());
        }
    }

    private static void transition(Journey journey, JourneyStatus target) {
        JourneyStatus current = journey.getJourneyStatus();
        if (!TRANSITIONS.get(current).contains(target)) {
            throw new InvalidRequestException("journeyStatus", "cannot change from " + current + " to " + target);
        }
        if (target == JourneyStatus.ACTIVE && journey.getActualStartedAt() == null) {
            journey.setActualStartedAt(now());
        }
        if (target == JourneyStatus.COMPLETED && journey.getActualCompletedAt() == null) {
            journey.setActualCompletedAt(now());
        }
        journey.setJourneyStatus(target);
    }

    /**
     * Unsets the current selected route first and flushes, so the partial unique index
     * {@code uq_journey_routes_selected} never sees two selected routes.
     */
    private void clearSelected(AuthenticatedUser user, UUID journeyId) {
        routes.findSelectedOwnedByJourney(user.id(), journeyId).ifPresent(current -> {
            current.setSelected(false);
            current.setSyncVersion(current.getSyncVersion() + 1);
            routes.saveAndFlush(current);
        });
    }

    private Journey owned(AuthenticatedUser user, UUID journeyId) {
        return journeys.findByIdAndUserIdAndDeletedAtIsNull(journeyId, user.id())
                .orElseThrow(() -> new ResourceNotFoundException(JOURNEY));
    }

    /** Same message whether the vehicle is missing, deleted or someone else's, so nothing is revealed. */
    private Vehicle ownedVehicle(AuthenticatedUser user, UUID vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, user.id())
                .orElseThrow(() -> new InvalidRequestException("vehicleId", "does not reference one of your vehicles"));
    }

    private static void requirePlanned(Journey journey, String field) {
        if (journey.getJourneyStatus() != JourneyStatus.PLANNED) {
            throw new InvalidRequestException(field, "can only change while the journey is PLANNED");
        }
    }

    private static void requireOpen(Journey journey) {
        JourneyStatus status = journey.getJourneyStatus();
        if (status == JourneyStatus.COMPLETED || status == JourneyStatus.CANCELLED) {
            throw new InvalidRequestException("journeyStatus", "routes cannot change on a " + status + " journey");
        }
    }

    private Vehicle vehicleForResponse(AuthenticatedUser user, Journey journey) {
        return vehicles.findByIdAndUserId(journey.getVehicleId(), user.id()).orElse(null);
    }
}
