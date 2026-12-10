package com.evora.backend.dto.session;

import com.evora.backend.dto.insight.DataProvenance;
import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Charging activity of the caller (or one of their vehicles) for sessions that started in {@code [from, to)}.
 * Sessions without a start time (still {@code PLANNED}) are not in any window.
 *
 * @param vehicleId        the vehicle filter, or {@code null} for all of the caller's vehicles
 * @param sessionsByStatus every status, with 0 where there are none
 * @param completed        totals over {@code COMPLETED} sessions only
 */
public record ChargingSessionSummaryResponse(
        UUID vehicleId,
        Instant from,
        Instant to,
        Map<ChargingSessionStatus, Long> sessionsByStatus,
        CompletedTotals completed) {

    /**
     * Each total sums only the sessions that report that value, and says how many did. Provenance is the
     * weakest among those sessions ({@code TELEMETRY} and {@code CPO_RECEIPT} are {@code MEASURED}).
     *
     * @param averageCostPerKwhInr {@code sum(cost) / sum(energy)} over completed sessions reporting both;
     *                             {@code null} when none do
     */
    public record CompletedTotals(
            long sessions,
            Map<ChargingDataSource, Long> sessionsBySource,
            BigDecimal energyDeliveredKwh,
            long sessionsWithEnergy,
            DataProvenance energyProvenance,
            BigDecimal totalCostInr,
            long sessionsWithCost,
            DataProvenance costProvenance,
            BigDecimal averageCostPerKwhInr,
            long sessionsWithEnergyAndCost) {
    }
}
