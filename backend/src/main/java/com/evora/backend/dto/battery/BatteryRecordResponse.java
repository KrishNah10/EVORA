package com.evora.backend.dto.battery;

import com.evora.backend.entity.BatteryConsumptionRecord;
import com.evora.backend.entity.enums.SocSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A stored battery reading of one of the caller's vehicles. */
public record BatteryRecordResponse(
        UUID id,
        UUID vehicleId,
        UUID journeyId,
        UUID journeyRouteId,
        Instant recordedAt,
        SocSource dataSource,
        BigDecimal socPct,
        BigDecimal sohPct,
        BigDecimal estimatedRemainingRangeKm,
        BigDecimal odometerKm,
        BigDecimal distanceDeltaKm,
        BigDecimal energyConsumedKwh,
        BigDecimal avgConsumptionWhPerKm,
        BigDecimal batteryTempCelsius,
        BigDecimal ambientTempCelsius,
        BigDecimal latitude,
        BigDecimal longitude,
        long changeSeq,
        Instant clientUpdatedAt,
        Instant createdAt) {

    public static BatteryRecordResponse from(BatteryConsumptionRecord record) {
        return new BatteryRecordResponse(
                record.getId(),
                record.getVehicleId(),
                record.getJourneyId(),
                record.getJourneyRouteId(),
                record.getRecordedAt(),
                record.getDataSource(),
                record.getSocPct(),
                record.getSohPct(),
                record.getEstimatedRemainingRangeKm(),
                record.getOdometerKm(),
                record.getDistanceDeltaKm(),
                record.getEnergyConsumedKwh(),
                record.getAvgConsumptionWhPerKm(),
                record.getBatteryTempCelsius(),
                record.getAmbientTempCelsius(),
                record.getLatitude(),
                record.getLongitude(),
                record.getChangeSeq(),
                record.getClientUpdatedAt(),
                record.getCreatedAt());
    }
}
