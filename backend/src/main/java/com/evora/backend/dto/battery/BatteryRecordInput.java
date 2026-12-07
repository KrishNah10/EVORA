package com.evora.backend.dto.battery;

import com.evora.backend.entity.enums.SocSource;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One battery observation or estimate for one of the caller's vehicles.
 *
 * @param id             optional client-generated UUID; re-sending a stored id returns the stored record unchanged,
 *                       so an interrupted upload can simply be retried
 * @param journeyId      optional journey of the caller the reading was taken on
 * @param journeyRouteId optional route of that journey; requires {@code journeyId}
 * @param recordedAt     when the device or vehicle took the reading; not in the future
 * @param latitude       optional position, rounded to 6 decimal places; requires {@code longitude}
 */
public record BatteryRecordInput(
        UUID id,
        @NotNull UUID vehicleId,
        UUID journeyId,
        UUID journeyRouteId,
        @NotNull Instant recordedAt,
        @NotNull SocSource dataSource,
        @NotNull @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal socPct,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal sohPct,
        @DecimalMin("0.000") @Digits(integer = 7, fraction = 3) BigDecimal estimatedRemainingRangeKm,
        @DecimalMin("0.000") @Digits(integer = 7, fraction = 3) BigDecimal odometerKm,
        @DecimalMin("0.000") @Digits(integer = 7, fraction = 3) BigDecimal distanceDeltaKm,
        @DecimalMin("0.000") @Digits(integer = 5, fraction = 3) BigDecimal energyConsumedKwh,
        @DecimalMin("0.000") @Digits(integer = 5, fraction = 3) BigDecimal avgConsumptionWhPerKm,
        @Digits(integer = 3, fraction = 2) BigDecimal batteryTempCelsius,
        @Digits(integer = 3, fraction = 2) BigDecimal ambientTempCelsius,
        @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
        Instant clientUpdatedAt) {
}
