package com.evora.backend.repository;

import com.evora.backend.entity.Vehicle;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * User-owned vehicles. Every read is scoped by the authenticated user id and excludes
 * soft-deleted tombstones; unscoped {@code findById}/{@code findAll} are intentionally not exposed.
 */
public interface VehicleRepository extends Repository<Vehicle, UUID> {

    Optional<Vehicle> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    Optional<Vehicle> findByIdAndUserId(UUID id, UUID userId);

    boolean existsById(UUID id);

    List<Vehicle> findAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<Vehicle> findAllByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID userId);

    Optional<Vehicle> findByUserIdAndDefaultVehicleTrueAndDeletedAtIsNull(UUID userId);

    <S extends Vehicle> S save(S vehicle);

    <S extends Vehicle> S saveAndFlush(S vehicle);
}
