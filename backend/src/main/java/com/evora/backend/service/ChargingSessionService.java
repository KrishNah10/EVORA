package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.blankToNull;
import static com.evora.backend.service.RequestValues.checkSyncVersion;
import static com.evora.backend.service.RequestValues.now;
import static com.evora.backend.service.RequestValues.observed;
import static com.evora.backend.service.RequestValues.requireExpectedSyncVersion;
import static com.evora.backend.service.RequestValues.resolveIdempotentReplay;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.session.ChargingSessionResponse;
import com.evora.backend.dto.session.CreateChargingSessionRequest;
import com.evora.backend.dto.session.UpdateChargingSessionRequest;
import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import com.evora.backend.exception.ActiveChargingSessionException;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.ChargingConnectorRepository;
import com.evora.backend.repository.ChargingSessionRepository;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.repository.JourneyRepository;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Charging sessions of the authenticated user's vehicles. Another user's session is reported exactly like a
 * missing one (404); a vehicle or journey in the request body must be one of the caller's own (400 otherwise).
 * <p>
 * Every mutation increments {@code sync_version}; conflict resolution belongs to the Phase 4 sync protocol.
 */
@Service
@DatabaseBacked
public class ChargingSessionService {

    private static final String SESSION = "Charging session";

    /** Allowed status transitions. {@code COMPLETED}, {@code ABORTED} and {@code FAILED} are final. */
    private static final Map<ChargingSessionStatus, Set<ChargingSessionStatus>> TRANSITIONS = Map.of(
            ChargingSessionStatus.PLANNED, EnumSet.of(ChargingSessionStatus.IN_PROGRESS,
                    ChargingSessionStatus.ABORTED, ChargingSessionStatus.FAILED),
            ChargingSessionStatus.IN_PROGRESS, EnumSet.of(ChargingSessionStatus.COMPLETED,
                    ChargingSessionStatus.ABORTED, ChargingSessionStatus.FAILED),
            ChargingSessionStatus.COMPLETED, EnumSet.noneOf(ChargingSessionStatus.class),
            ChargingSessionStatus.ABORTED, EnumSet.noneOf(ChargingSessionStatus.class),
            ChargingSessionStatus.FAILED, EnumSet.noneOf(ChargingSessionStatus.class));

    private final ChargingSessionRepository sessions;
    private final VehicleRepository vehicles;
    private final JourneyRepository journeys;
    private final ChargingStationRepository stations;
    private final ChargingConnectorRepository connectors;
    private final UserSyncStateRepository syncStates;

    public ChargingSessionService(ChargingSessionRepository sessions, VehicleRepository vehicles,
            JourneyRepository journeys, ChargingStationRepository stations, ChargingConnectorRepository connectors,
            UserSyncStateRepository syncStates) {
        this.sessions = sessions;
        this.vehicles = vehicles;
        this.journeys = journeys;
        this.stations = stations;
        this.connectors = connectors;
        this.syncStates = syncStates;
    }

    /**
     * All sessions, most recent first (sessions not started yet lead), or, with {@code journeyId}, the stops of
     * that journey in chronological order. Someone else's journey simply has no sessions.
     */
    @Transactional(readOnly = true)
    public List<ChargingSessionResponse> list(AuthenticatedUser user, UUID journeyId) {
        List<ChargingSession> found = journeyId == null
                ? sessions.findAllByUserIdAndDeletedAtIsNullOrderByStartedAtDescCreatedAtDesc(user.id())
                : sessions.findAllByUserIdAndJourneyIdAndDeletedAtIsNullOrderByStartedAtAscCreatedAtAsc(
                        user.id(), journeyId);
        return found.stream().map(ChargingSessionResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ChargingSessionResponse get(AuthenticatedUser user, UUID sessionId) {
        return ChargingSessionResponse.from(owned(user, sessionId));
    }

    @Transactional
    public IdempotentResult<ChargingSessionResponse> create(AuthenticatedUser user, CreateChargingSessionRequest request) {
        syncStates.lockForUpdate(user.id());
        UUID id = request.id() != null ? request.id() : UUID.randomUUID();
        String payloadHash = IdempotencyHashing.forChargingSession(id, request);
        if (request.id() != null) {
            syncStates.lockCreateId(id);
            Optional<IdempotentResult<ChargingSessionResponse>> replay = resolveIdempotentReplay(
                    sessions.findByIdAndUserId(id, user.id()),
                    ChargingSession::isDeleted,
                    ChargingSession::getCreatePayloadHash,
                    payloadHash,
                    () -> sessions.existsById(id),
                    ChargingSessionResponse::from);
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        ChargingSession session = new ChargingSession(id);
        session.setUserId(user.id());
        session.setVehicleId(ownedVehicle(user, request.vehicleId()));
        if (request.journeyId() != null) {
            session.setJourneyId(ownedJourney(user, request.journeyId()));
        }
        setLocation(session, request.stationId(), request.connectorId());
        session.setAdHocLocationName(blankToNull(request.adHocLocationName()));
        session.setDataSource(request.dataSource());
        session.setStartedAt(observed("startedAt", request.startedAt()));
        session.setEndedAt(observed("endedAt", request.endedAt()));
        session.setStartSocPct(request.startSocPct());
        session.setEndSocPct(request.endSocPct());
        session.setEnergyDeliveredKwh(request.energyDeliveredKwh());
        session.setPeakPowerKw(request.peakPowerKw());
        session.setTotalCostInr(request.totalCostInr());
        ChargingSessionStatus status = request.sessionStatus() != null
                ? request.sessionStatus() : ChargingSessionStatus.PLANNED;
        session.setSessionStatus(status);
        if (status == ChargingSessionStatus.IN_PROGRESS && session.getStartedAt() == null) {
            session.setStartedAt(now());
        }
        checkTimeOrder(session);
        checkSocOrder(session);
        checkSingleActive(user, session);
        session.setClientUpdatedAt(request.clientUpdatedAt());
        session.setCreatePayloadHash(payloadHash);
        return IdempotentResult.created(ChargingSessionResponse.from(sessions.saveAndFlush(session)));
    }

    @Transactional
    public ChargingSessionResponse update(AuthenticatedUser user, UUID sessionId, UpdateChargingSessionRequest request) {
        long expectedVersion = requireExpectedSyncVersion(request.expectedSyncVersion());
        syncStates.lockForUpdate(user.id());
        ChargingSession session = owned(user, sessionId);
        checkSyncVersion(
                "CHARGING_SESSION", expectedVersion, session.getSyncVersion(), () -> ChargingSessionResponse.from(session));
        if (request.vehicleId() != null) {
            session.setVehicleId(ownedVehicle(user, request.vehicleId()));
        }
        if (request.journeyId() != null) {
            session.setJourneyId(ownedJourney(user, request.journeyId()));
        }
        if (request.stationId() != null) {
            setLocation(session, request.stationId(), request.connectorId());
        } else if (request.connectorId() != null) {
            setLocation(session, session.getStationId(), request.connectorId());
        }
        if (request.adHocLocationName() != null) {
            session.setAdHocLocationName(blankToNull(request.adHocLocationName()));
        }
        if (request.dataSource() != null) {
            session.setDataSource(request.dataSource());
        }
        if (request.startedAt() != null) {
            session.setStartedAt(observed("startedAt", request.startedAt()));
        }
        if (request.endedAt() != null) {
            session.setEndedAt(observed("endedAt", request.endedAt()));
        }
        if (request.startSocPct() != null) {
            session.setStartSocPct(request.startSocPct());
        }
        if (request.endSocPct() != null) {
            session.setEndSocPct(request.endSocPct());
        }
        if (request.energyDeliveredKwh() != null) {
            session.setEnergyDeliveredKwh(request.energyDeliveredKwh());
        }
        if (request.peakPowerKw() != null) {
            session.setPeakPowerKw(request.peakPowerKw());
        }
        if (request.totalCostInr() != null) {
            session.setTotalCostInr(request.totalCostInr());
        }
        if (request.sessionStatus() != null && request.sessionStatus() != session.getSessionStatus()) {
            transition(session, request.sessionStatus());
        }
        checkTimeOrder(session);
        checkSocOrder(session);
        checkSingleActive(user, session);
        if (request.clientUpdatedAt() != null) {
            session.setClientUpdatedAt(request.clientUpdatedAt());
        }
        session.setSyncVersion(session.getSyncVersion() + 1);
        return ChargingSessionResponse.from(sessions.saveAndFlush(session));
    }

    /** Soft delete: the row becomes a tombstone so offline clients can learn about the deletion. */
    @Transactional
    public void delete(AuthenticatedUser user, UUID sessionId, Long expectedSyncVersion) {
        long expectedVersion = requireExpectedSyncVersion(expectedSyncVersion);
        syncStates.lockForUpdate(user.id());
        ChargingSession session = owned(user, sessionId);
        checkSyncVersion(
                "CHARGING_SESSION", expectedVersion, session.getSyncVersion(), () -> ChargingSessionResponse.from(session));
        session.setDeletedAt(now());
        session.setSyncVersion(session.getSyncVersion() + 1);
        sessions.saveAndFlush(session);
    }

    private static void transition(ChargingSession session, ChargingSessionStatus target) {
        ChargingSessionStatus current = session.getSessionStatus();
        if (!TRANSITIONS.get(current).contains(target)) {
            throw new InvalidRequestException("sessionStatus", "cannot change from " + current + " to " + target);
        }
        if (target == ChargingSessionStatus.IN_PROGRESS && session.getStartedAt() == null) {
            session.setStartedAt(now());
        }
        if (current == ChargingSessionStatus.IN_PROGRESS && session.getEndedAt() == null) {
            session.setEndedAt(now());
        }
        session.setSessionStatus(target);
    }

    /**
     * Sets the catalog location. A connector needs a station and must belong to it; the database enforces the
     * same rule, but checking here gives the client a field-level 400 instead of a generic conflict.
     */
    private void setLocation(ChargingSession session, UUID stationId, UUID connectorId) {
        if (stationId == null) {
            if (connectorId != null) {
                throw new InvalidRequestException("connectorId", "requires stationId");
            }
            return;
        }
        if (!stations.existsById(stationId)) {
            throw new InvalidRequestException("stationId", "does not reference a known charging station");
        }
        if (connectorId != null && connectors.findByIdAndStationId(connectorId, stationId).isEmpty()) {
            throw new InvalidRequestException("connectorId", "does not belong to the station");
        }
        session.setStationId(stationId);
        session.setConnectorId(connectorId);
    }

    private static void checkTimeOrder(ChargingSession session) {
        Instant started = session.getStartedAt();
        Instant ended = session.getEndedAt();
        if (started != null && ended != null && ended.isBefore(started)) {
            throw new InvalidRequestException("endedAt", "must not be before startedAt");
        }
    }

    /** Charging does not lower the state of charge. */
    private static void checkSocOrder(ChargingSession session) {
        BigDecimal start = session.getStartSocPct();
        BigDecimal end = session.getEndSocPct();
        if (start != null && end != null && end.compareTo(start) < 0) {
            throw new InvalidRequestException("endSocPct", "must not be below startSocPct");
        }
    }

    /**
     * At most one session per vehicle may be {@code IN_PROGRESS}. Every session write holds the caller's sync lock,
     * so two concurrent requests cannot both pass this check.
     */
    private void checkSingleActive(AuthenticatedUser user, ChargingSession session) {
        if (session.getSessionStatus() != ChargingSessionStatus.IN_PROGRESS) {
            return;
        }
        sessions.findAllByUserIdAndVehicleIdAndSessionStatusAndDeletedAtIsNull(
                        user.id(), session.getVehicleId(), ChargingSessionStatus.IN_PROGRESS).stream()
                .filter(other -> !other.getId().equals(session.getId()))
                .findFirst()
                .ifPresent(other -> {
                    throw new ActiveChargingSessionException(other.getId());
                });
    }

    private ChargingSession owned(AuthenticatedUser user, UUID sessionId) {
        return sessions.findByIdAndUserIdAndDeletedAtIsNull(sessionId, user.id())
                .orElseThrow(() -> new ResourceNotFoundException(SESSION));
    }

    /** Same message whether the vehicle is missing, deleted or someone else's, so nothing is revealed. */
    private UUID ownedVehicle(AuthenticatedUser user, UUID vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, user.id())
                .orElseThrow(() -> new InvalidRequestException("vehicleId", "does not reference one of your vehicles"))
                .getId();
    }

    private UUID ownedJourney(AuthenticatedUser user, UUID journeyId) {
        return journeys.findByIdAndUserIdAndDeletedAtIsNull(journeyId, user.id())
                .orElseThrow(() -> new InvalidRequestException("journeyId", "does not reference one of your journeys"))
                .getId();
    }
}
