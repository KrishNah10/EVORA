package com.evora.backend.repository;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.entity.enums.ConnectorType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Radius search over the shared station catalog. A bounding box (served by {@code idx_charging_stations_geo})
 * narrows the candidates; the haversine distance then filters and orders them in the database, so the nearest
 * stations are returned even when the box holds more than the limit.
 */
@Repository
@DatabaseBacked
public class StationNearbyQueries {

    private static final String SQL = """
            SELECT id, distance_km FROM (
                SELECT s.id,
                       2 * :earthRadiusKm * asin(least(1, sqrt(
                           power(sin(radians(s.latitude - :lat) / 2), 2)
                           + cos(radians(:lat)) * cos(radians(s.latitude))
                             * power(sin(radians(s.longitude - :lon) / 2), 2)))) AS distance_km
                FROM evora.charging_stations s
                WHERE s.latitude BETWEEN :minLat AND :maxLat
                  AND s.longitude BETWEEN :minLon AND :maxLon
                  AND EXISTS (SELECT 1 FROM evora.charging_connectors c
                              WHERE c.station_id = s.id
                                AND c.connector_type IN (:types)
                                AND c.max_power_kw >= :minPowerKw)
            ) candidates
            WHERE distance_km <= :radiusKm
            ORDER BY distance_km, id
            LIMIT :limit
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public StationNearbyQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    public record Hit(UUID stationId, double distanceKm) {
    }

    /** Nearest first; ties broken by id so truncation is deterministic. */
    public List<Hit> nearby(double lat, double lon, double radiusKm, double earthRadiusKm, double minLat,
            double maxLat, double minLon, double maxLon, Collection<ConnectorType> types, BigDecimal minPowerKw,
            int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("lat", lat)
                .addValue("lon", lon)
                .addValue("radiusKm", radiusKm)
                .addValue("earthRadiusKm", earthRadiusKm)
                .addValue("minLat", minLat)
                .addValue("maxLat", maxLat)
                .addValue("minLon", minLon)
                .addValue("maxLon", maxLon)
                .addValue("types", types.stream().map(Enum::name).toList())
                .addValue("minPowerKw", minPowerKw)
                .addValue("limit", limit);
        return jdbc.query(SQL, params,
                (rs, n) -> new Hit(rs.getObject("id", UUID.class), rs.getDouble("distance_km")));
    }
}
