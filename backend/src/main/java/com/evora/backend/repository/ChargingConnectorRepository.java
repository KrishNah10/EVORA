package com.evora.backend.repository;

import com.evora.backend.entity.ChargingConnector;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Connectors of shared charging stations.
 */
public interface ChargingConnectorRepository extends JpaRepository<ChargingConnector, UUID> {

    List<ChargingConnector> findAllByStationIdOrderByConnectorCodeAsc(UUID stationId);

    /** Connectors of several stations in one query (avoids one query per station in search results). */
    List<ChargingConnector> findAllByStationIdInOrderByConnectorCodeAsc(Collection<UUID> stationIds);

    Optional<ChargingConnector> findByIdAndStationId(UUID id, UUID stationId);
}
