package com.evora.backend.repository;

import com.evora.backend.entity.BatteryConsumptionRecord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * User-owned battery time series; all reads are owner-scoped.
 */
public interface BatteryConsumptionRecordRepository extends Repository<BatteryConsumptionRecord, UUID> {

    /** Latest known state of charge for an owned vehicle. */
    Optional<BatteryConsumptionRecord> findFirstByUserIdAndVehicleIdOrderByRecordedAtDesc(UUID userId, UUID vehicleId);

    List<BatteryConsumptionRecord> findAllByUserIdAndVehicleIdAndRecordedAtBetweenOrderByRecordedAtAsc(
            UUID userId, UUID vehicleId, Instant fromInclusive, Instant toInclusive);

    List<BatteryConsumptionRecord> findAllByUserIdAndJourneyIdOrderByRecordedAtAsc(UUID userId, UUID journeyId);

    <S extends BatteryConsumptionRecord> S save(S batteryConsumptionRecord);

    <S extends BatteryConsumptionRecord> S saveAndFlush(S batteryConsumptionRecord);
}
