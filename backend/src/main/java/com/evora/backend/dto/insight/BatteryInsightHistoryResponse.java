package com.evora.backend.dto.insight;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Readings of one vehicle grouped into calendar buckets in the caller's profile time zone. Buckets without
 * readings are omitted.
 */
public record BatteryInsightHistoryResponse(
        UUID vehicleId,
        Instant from,
        Instant to,
        HistoryBucket bucket,
        String timezone,
        List<Bucket> buckets) {

    /**
     * @param bucketStart  first local date of the bucket (weeks start on Monday)
     * @param latestSohPct the last state-of-health value recorded in the bucket, or {@code null}
     */
    public record Bucket(
            LocalDate bucketStart,
            long readingCount,
            BigDecimal minSocPct,
            BigDecimal maxSocPct,
            BigDecimal avgSocPct,
            EnergyEfficiency efficiency,
            BigDecimal latestSohPct) {
    }
}
