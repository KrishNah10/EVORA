package com.evora.backend.dto.session;

import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Partial update; {@code null} leaves a field unchanged and {@code ""} clears {@code adHocLocationName}.
 * <p>
 * Measurements and links can be corrected in any status (a CPO receipt often arrives after the session ends).
 * A new {@code stationId} replaces the connector with {@code connectorId} (none when omitted); a
 * {@code connectorId} alone must belong to the current station. {@code sessionStatus} moves through the allowed
 * transitions only; start and end times are recorded automatically unless the client supplies the times it saw.
 */
public record UpdateChargingSessionRequest(
        @NotNull @Min(1) Long expectedSyncVersion,
        UUID vehicleId,
        UUID journeyId,
        UUID stationId,
        UUID connectorId,
        @Size(max = 160) String adHocLocationName,
        ChargingSessionStatus sessionStatus,
        ChargingDataSource dataSource,
        Instant startedAt,
        Instant endedAt,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal startSocPct,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal endSocPct,
        @DecimalMin("0.000") @Digits(integer = 5, fraction = 3) BigDecimal energyDeliveredKwh,
        @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal peakPowerKw,
        @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal totalCostInr,
        Instant clientUpdatedAt) {
}
