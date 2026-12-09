package com.evora.backend.repository;

import com.evora.backend.entity.BatteryConsumptionRecord;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * User-owned battery time series; all reads are owner-scoped.
 */
public interface BatteryConsumptionRecordRepository extends Repository<BatteryConsumptionRecord, UUID> {

    /** Latest known state of charge for an owned vehicle. */
    Optional<BatteryConsumptionRecord> findFirstByUserIdAndVehicleIdOrderByRecordedAtDesc(UUID userId, UUID vehicleId);

    /** Latest reading that carries a state-of-health value; state of health is never estimated by the server. */
    Optional<BatteryConsumptionRecord> findFirstByUserIdAndVehicleIdAndSohPctIsNotNullOrderByRecordedAtDesc(
            UUID userId, UUID vehicleId);

    List<BatteryConsumptionRecord> findAllByUserIdAndVehicleIdAndRecordedAtBetweenOrderByRecordedAtAsc(
            UUID userId, UUID vehicleId, Instant fromInclusive, Instant toInclusive);

    List<BatteryConsumptionRecord> findAllByUserIdAndJourneyIdOrderByRecordedAtAsc(UUID userId, UUID journeyId);

    Optional<BatteryConsumptionRecord> findByIdAndUserId(UUID id, UUID userId);

    /** The caller's readings among {@code ids}: lets a retried upload skip what is already stored. */
    List<BatteryConsumptionRecord> findAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    /** Readings of a vehicle in {@code [from, to)}, oldest first, ties broken by id for a stable order. */
    @Query("""
            select r from BatteryConsumptionRecord r
            where r.userId = :userId and r.vehicleId = :vehicleId
              and r.recordedAt >= :from and r.recordedAt < :to
            order by r.recordedAt asc, r.id asc
            """)
    List<BatteryConsumptionRecord> findVehicleWindow(@Param("userId") UUID userId,
            @Param("vehicleId") UUID vehicleId, @Param("from") Instant from, @Param("to") Instant to, Limit limit);

    /** Readings taken on a journey, oldest first. */
    @Query("""
            select r from BatteryConsumptionRecord r
            where r.userId = :userId and r.journeyId = :journeyId
            order by r.recordedAt asc, r.id asc
            """)
    List<BatteryConsumptionRecord> findJourneyReadings(
            @Param("userId") UUID userId, @Param("journeyId") UUID journeyId, Limit limit);

    <S extends BatteryConsumptionRecord> S save(S batteryConsumptionRecord);

    <S extends BatteryConsumptionRecord> List<S> saveAllAndFlush(Iterable<S> batteryConsumptionRecords);

    <S extends BatteryConsumptionRecord> S saveAndFlush(S batteryConsumptionRecord);
}
