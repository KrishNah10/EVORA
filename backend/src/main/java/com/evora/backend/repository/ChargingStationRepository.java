package com.evora.backend.repository;

import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.StationExternalSource;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Shared charging station catalog.
 */
public interface ChargingStationRepository extends JpaRepository<ChargingStation, UUID> {

    Optional<ChargingStation> findByExternalSourceAndExternalStationId(
            StationExternalSource externalSource, String externalStationId);

    /**
     * Bounding-box search backed by {@code idx_charging_stations_geo}.
     */
    List<ChargingStation> findAllByLatitudeBetweenAndLongitudeBetween(
            BigDecimal minLatitude, BigDecimal maxLatitude, BigDecimal minLongitude, BigDecimal maxLongitude);

    /**
     * Stations inside a bounding box that have at least one connector of the given types with at least the
     * given power, in a stable order (name, then id) so clients can rely on truncation being deterministic.
     */
    @Query("""
            select s from ChargingStation s
            where s.latitude between :minLatitude and :maxLatitude
              and s.longitude between :minLongitude and :maxLongitude
              and exists (select 1 from ChargingConnector c
                          where c.stationId = s.id
                            and c.connectorType in :connectorTypes
                            and c.maxPowerKw >= :minPowerKw)
            order by s.name asc, s.id asc
            """)
    List<ChargingStation> searchBoundingBox(
            @Param("minLatitude") BigDecimal minLatitude, @Param("maxLatitude") BigDecimal maxLatitude,
            @Param("minLongitude") BigDecimal minLongitude, @Param("maxLongitude") BigDecimal maxLongitude,
            @Param("connectorTypes") Collection<ConnectorType> connectorTypes,
            @Param("minPowerKw") BigDecimal minPowerKw,
            Limit limit);
}
