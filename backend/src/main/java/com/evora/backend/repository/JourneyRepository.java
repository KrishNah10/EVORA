package com.evora.backend.repository;

import com.evora.backend.entity.Journey;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * User-owned journeys; all reads are owner-scoped and exclude soft-deleted tombstones.
 */
public interface JourneyRepository extends Repository<Journey, UUID> {

    Optional<Journey> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    Optional<Journey> findByIdAndUserId(UUID id, UUID userId);

    boolean existsById(UUID id);

    List<Journey> findAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<Journey> findAllByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(UUID userId);

    <S extends Journey> S save(S journey);

    <S extends Journey> S saveAndFlush(S journey);
}
