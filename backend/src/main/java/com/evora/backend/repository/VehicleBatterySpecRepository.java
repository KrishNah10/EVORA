package com.evora.backend.repository;

import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.VehicleCategory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Shared (non user-owned) battery specification catalog.
 */
public interface VehicleBatterySpecRepository extends JpaRepository<VehicleBatterySpec, UUID> {

    List<VehicleBatterySpec> findAllByVehicleCategoryOrderByMakeAscModelAsc(VehicleCategory vehicleCategory);

    List<VehicleBatterySpec> findAllByVerifiedCatalogTrueOrderByMakeAscModelAsc();
}
