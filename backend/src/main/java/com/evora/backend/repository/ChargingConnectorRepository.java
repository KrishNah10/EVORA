package com.evora.backend.repository;

import com.evora.backend.entity.ChargingConnector;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Connectors of shared charging stations.
 */
public interface ChargingConnectorRepository extends JpaRepository<ChargingConnector, UUID> {

    List<ChargingConnector> findAllByStationIdOrderByConnectorCodeAsc(UUID stationId);

    Optional<ChargingConnector> findByIdAndStationId(UUID id, UUID stationId);
}
