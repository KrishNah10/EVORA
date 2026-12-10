package com.evora.backend.repository;

import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * User-owned charging sessions; all reads are owner-scoped and exclude soft-deleted tombstones.
 */
public interface ChargingSessionRepository extends Repository<ChargingSession, UUID> {

    Optional<ChargingSession> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** Live sessions of one vehicle in a given state; used to keep at most one session in progress per vehicle. */
    List<ChargingSession> findAllByUserIdAndVehicleIdAndSessionStatusAndDeletedAtIsNull(
            UUID userId, UUID vehicleId, ChargingSessionStatus sessionStatus);

    Optional<ChargingSession> findByIdAndUserId(UUID id, UUID userId);

    boolean existsById(UUID id);

    List<ChargingSession> findAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<ChargingSession> findAllByUserIdAndDeletedAtIsNullOrderByStartedAtDesc(UUID userId);

    /** Most recent first; sessions not started yet (no {@code startedAt}) come first, newest created first. */
    List<ChargingSession> findAllByUserIdAndDeletedAtIsNullOrderByStartedAtDescCreatedAtDesc(UUID userId);

    List<ChargingSession> findAllByUserIdAndJourneyIdAndDeletedAtIsNullOrderByStartedAtAsc(UUID userId, UUID journeyId);

    /** Chronological stops of one journey; sessions not started yet come last. */
    List<ChargingSession> findAllByUserIdAndJourneyIdAndDeletedAtIsNullOrderByStartedAtAscCreatedAtAsc(
            UUID userId, UUID journeyId);

    <S extends ChargingSession> S save(S session);

    <S extends ChargingSession> S saveAndFlush(S session);
}
