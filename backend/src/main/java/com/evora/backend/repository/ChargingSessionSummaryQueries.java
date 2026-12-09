package com.evora.backend.repository;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Owner-scoped aggregates over live (not deleted) charging sessions, computed in the database. */
@Repository
@DatabaseBacked
public class ChargingSessionSummaryQueries {

    private static final String DONE = "session_status = 'COMPLETED'";
    private static final String ENERGY = DONE + " AND energy_delivered_kwh IS NOT NULL";
    private static final String COST = DONE + " AND total_cost_inr IS NOT NULL";
    private static final String BOTH = ENERGY + " AND total_cost_inr IS NOT NULL";

    private final NamedParameterJdbcTemplate jdbc;

    public ChargingSessionSummaryQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    public record Totals(long sessions, BigDecimal energyKwh, long energySessions, long energyEstimated,
            long energyManual, BigDecimal costInr, long costSessions, long costEstimated, long costManual,
            BigDecimal bothEnergyKwh, BigDecimal bothCostInr, long bothSessions) {
    }

    public Map<ChargingSessionStatus, Long> countByStatus(UUID userId, UUID vehicleId, Instant from, Instant to) {
        Map<ChargingSessionStatus, Long> counts = new EnumMap<>(ChargingSessionStatus.class);
        for (ChargingSessionStatus status : ChargingSessionStatus.values()) {
            counts.put(status, 0L);
        }
        jdbc.query("SELECT session_status, count(*) AS n " + scope(vehicleId) + " GROUP BY session_status",
                params(userId, vehicleId, from, to),
                rs -> {
                    counts.put(ChargingSessionStatus.valueOf(rs.getString("session_status")), rs.getLong("n"));
                });
        return counts;
    }

    public Map<ChargingDataSource, Long> completedBySource(UUID userId, UUID vehicleId, Instant from, Instant to) {
        Map<ChargingDataSource, Long> counts = new EnumMap<>(ChargingDataSource.class);
        for (ChargingDataSource source : ChargingDataSource.values()) {
            counts.put(source, 0L);
        }
        jdbc.query("SELECT data_source, count(*) AS n " + scope(vehicleId) + " AND " + DONE + " GROUP BY data_source",
                params(userId, vehicleId, from, to),
                rs -> {
                    counts.put(ChargingDataSource.valueOf(rs.getString("data_source")), rs.getLong("n"));
                });
        return counts;
    }

    public Totals completedTotals(UUID userId, UUID vehicleId, Instant from, Instant to) {
        String sql = """
                SELECT count(*) FILTER (WHERE %1$s) AS sessions,
                       coalesce(sum(energy_delivered_kwh) FILTER (WHERE %2$s), 0) AS energy,
                       count(*) FILTER (WHERE %2$s) AS energy_sessions,
                       count(*) FILTER (WHERE %2$s AND data_source = 'ESTIMATED') AS energy_estimated,
                       count(*) FILTER (WHERE %2$s AND data_source = 'MANUAL') AS energy_manual,
                       coalesce(sum(total_cost_inr) FILTER (WHERE %3$s), 0) AS cost,
                       count(*) FILTER (WHERE %3$s) AS cost_sessions,
                       count(*) FILTER (WHERE %3$s AND data_source = 'ESTIMATED') AS cost_estimated,
                       count(*) FILTER (WHERE %3$s AND data_source = 'MANUAL') AS cost_manual,
                       coalesce(sum(energy_delivered_kwh) FILTER (WHERE %4$s), 0) AS both_energy,
                       coalesce(sum(total_cost_inr) FILTER (WHERE %4$s), 0) AS both_cost,
                       count(*) FILTER (WHERE %4$s) AS both_sessions
                """.formatted(DONE, ENERGY, COST, BOTH) + scope(vehicleId);
        return jdbc.queryForObject(sql, params(userId, vehicleId, from, to), (rs, n) -> new Totals(
                rs.getLong("sessions"), rs.getBigDecimal("energy"), rs.getLong("energy_sessions"),
                rs.getLong("energy_estimated"), rs.getLong("energy_manual"), rs.getBigDecimal("cost"),
                rs.getLong("cost_sessions"), rs.getLong("cost_estimated"), rs.getLong("cost_manual"),
                rs.getBigDecimal("both_energy"), rs.getBigDecimal("both_cost"), rs.getLong("both_sessions")));
    }

    /** The vehicle filter is added to the SQL only when given, so no untyped null parameter reaches PostgreSQL. */
    private static String scope(UUID vehicleId) {
        return """
                 FROM evora.charging_sessions
                WHERE user_id = :userId AND deleted_at IS NULL
                  AND started_at >= :from AND started_at < :to
                """ + (vehicleId == null ? "" : "  AND vehicle_id = :vehicleId\n");
    }

    private static MapSqlParameterSource params(UUID userId, UUID vehicleId, Instant from, Instant to) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
                .addValue("to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC));
        if (vehicleId != null) {
            params.addValue("vehicleId", vehicleId);
        }
        return params;
    }
}
