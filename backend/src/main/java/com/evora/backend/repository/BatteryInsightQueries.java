package com.evora.backend.repository;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.entity.enums.SocSource;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read-only aggregates over the battery time series of one vehicle, computed in the database so a year of readings
 * is never loaded into memory. Every query is scoped to the owner.
 */
@Repository
@DatabaseBacked
public class BatteryInsightQueries {

    /** A reading contributes to efficiency only when it carries both an energy and a distance value. */
    private static final String BOTH = "energy_consumed_kwh IS NOT NULL AND distance_delta_km IS NOT NULL";

    private static final String AGGREGATES = """
            count(*) AS reading_count,
            min(soc_pct) AS min_soc,
            max(soc_pct) AS max_soc,
            avg(soc_pct) AS avg_soc,
            count(*) FILTER (WHERE %1$s) AS eff_readings,
            coalesce(sum(distance_delta_km) FILTER (WHERE %1$s), 0) AS eff_distance,
            coalesce(sum(energy_consumed_kwh) FILTER (WHERE %1$s), 0) AS eff_energy,
            count(*) FILTER (WHERE %1$s AND data_source = 'ESTIMATED') AS eff_estimated,
            count(*) FILTER (WHERE %1$s AND data_source = 'MANUAL') AS eff_manual
            """.formatted(BOTH);

    private static final String SCOPE = """
            FROM evora.battery_consumption_records
            WHERE user_id = :userId AND vehicle_id = :vehicleId
              AND recorded_at >= :from AND recorded_at < :to
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public BatteryInsightQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    /** Aggregates of the readings in a window; the counts are zero and the values null when there are none. */
    public record Aggregates(long readingCount, BigDecimal minSocPct, BigDecimal maxSocPct, BigDecimal avgSocPct,
            long efficiencyReadings, BigDecimal efficiencyDistanceKm, BigDecimal efficiencyEnergyKwh,
            long efficiencyEstimated, long efficiencyUserEntered) {
    }

    public record BucketRow(LocalDate bucketStart, Aggregates aggregates, BigDecimal latestSohPct) {
    }

    public Aggregates window(UUID userId, UUID vehicleId, Instant from, Instant to) {
        return jdbc.queryForObject("SELECT " + AGGREGATES + SCOPE, params(userId, vehicleId, from, to),
                (rs, n) -> aggregates(rs));
    }

    public Map<SocSource, Long> countBySource(UUID userId, UUID vehicleId, Instant from, Instant to) {
        Map<SocSource, Long> counts = new EnumMap<>(SocSource.class);
        for (SocSource source : SocSource.values()) {
            counts.put(source, 0L);
        }
        jdbc.query("SELECT data_source, count(*) AS n " + SCOPE + " GROUP BY data_source",
                params(userId, vehicleId, from, to),
                rs -> {
                    counts.put(SocSource.valueOf(rs.getString("data_source")), rs.getLong("n"));
                });
        return counts;
    }

    /**
     * Readings grouped by calendar bucket in {@code zone}; weeks start on Monday (ISO). Buckets without readings
     * are not returned.
     *
     * @param unit {@code day}, {@code week} or {@code month}
     * @param zone an IANA zone id, already validated by the caller
     */
    public List<BucketRow> buckets(UUID userId, UUID vehicleId, Instant from, Instant to, String unit, String zone) {
        String sql = """
                SELECT CAST(date_trunc(CAST(:unit AS text), recorded_at AT TIME ZONE CAST(:zone AS text)) AS date)
                           AS bucket_start,
                       %s,
                       (array_agg(soh_pct ORDER BY recorded_at DESC) FILTER (WHERE soh_pct IS NOT NULL))[1]
                           AS latest_soh
                %s
                GROUP BY bucket_start
                ORDER BY bucket_start
                """.formatted(AGGREGATES, SCOPE);
        MapSqlParameterSource params = params(userId, vehicleId, from, to)
                .addValue("unit", unit)
                .addValue("zone", zone);
        return jdbc.query(sql, params, (rs, n) -> new BucketRow(
                rs.getObject("bucket_start", LocalDate.class), aggregates(rs), rs.getBigDecimal("latest_soh")));
    }

    private static MapSqlParameterSource params(UUID userId, UUID vehicleId, Instant from, Instant to) {
        return new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("vehicleId", vehicleId)
                .addValue("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
                .addValue("to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC));
    }

    private static Aggregates aggregates(ResultSet rs) throws SQLException {
        return new Aggregates(
                rs.getLong("reading_count"),
                rs.getBigDecimal("min_soc"),
                rs.getBigDecimal("max_soc"),
                rs.getBigDecimal("avg_soc"),
                rs.getLong("eff_readings"),
                rs.getBigDecimal("eff_distance"),
                rs.getBigDecimal("eff_energy"),
                rs.getLong("eff_estimated"),
                rs.getLong("eff_manual"));
    }
}
