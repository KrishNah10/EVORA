package com.evora.backend.dto.insight;

import com.evora.backend.entity.enums.SocSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Battery and energy summary for one of the caller's vehicles. Every figure carries its provenance; state of
 * health is only ever reported from a reading that contains it and is never estimated by the server.
 *
 * @param latestReading the most recent reading of the vehicle at any time (not limited to the window)
 * @param stateOfHealth the most recent reading that carries a state-of-health value, or {@code null} when none does
 * @param window        aggregates over the readings recorded in {@code [from, to)}
 */
public record BatteryInsightsResponse(
        UUID vehicleId,
        Instant from,
        Instant to,
        SpecReference spec,
        Reading latestReading,
        StateOfHealth stateOfHealth,
        WindowSummary window) {

    /** Published figures of the vehicle's battery spec; always {@code CATALOGUE} provenance. */
    public record SpecReference(
            UUID batterySpecId,
            BigDecimal usableCapacityKwh,
            BigDecimal catalogueEfficiencyWhPerKm,
            DataProvenance provenance) {
    }

    public record Reading(UUID recordId, Instant recordedAt, BigDecimal socPct, SocSource dataSource,
            DataProvenance provenance) {
    }

    public record StateOfHealth(UUID recordId, Instant recordedAt, BigDecimal sohPct, SocSource dataSource,
            DataProvenance provenance) {
    }

    public record WindowSummary(
            long readingCount,
            Map<SocSource, Long> readingsBySource,
            BigDecimal minSocPct,
            BigDecimal maxSocPct,
            BigDecimal avgSocPct,
            EnergyEfficiency efficiency) {
    }
}
