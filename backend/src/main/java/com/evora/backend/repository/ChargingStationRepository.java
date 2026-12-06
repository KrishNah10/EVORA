package com.evora.backend.repository;

import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.enums.StationExternalSource;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
