package com.evora.backend.repository;

import com.evora.backend.entity.VehicleBatterySpecSource;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Read-only provenance of the shared battery specification catalog. */
public interface VehicleBatterySpecSourceRepository extends Repository<VehicleBatterySpecSource, UUID> {

    List<VehicleBatterySpecSource> findAllByBatterySpecIdOrderByPublishedOnAscSourceUrlAsc(UUID batterySpecId);

    List<VehicleBatterySpecSource> findAllByBatterySpecIdInOrderByPublishedOnAscSourceUrlAsc(Collection<UUID> specIds);
}
