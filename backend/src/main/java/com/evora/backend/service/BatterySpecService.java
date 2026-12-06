package com.evora.backend.service;

import com.evora.backend.dto.spec.BatterySpecResponse;
import com.evora.backend.entity.enums.VehicleCategory;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import java.util.List;
import java.util.UUID;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only access to the shared battery specification catalog.
 * <p>
 * The API offers no way to create specifications: {@code vehicle_battery_specs} has no owner column, so a
 * user-created row would be visible to and referenced by everyone. Catalog curation is an operator task.
 */
@Service
@DatabaseBacked
public class BatterySpecService {

    private final VehicleBatterySpecRepository specs;

    public BatterySpecService(VehicleBatterySpecRepository specs) {
        this.specs = specs;
    }

    /** Verified catalog entries, optionally limited to one vehicle category, sorted by make and model. */
    @Transactional(readOnly = true)
    public List<BatterySpecResponse> catalog(VehicleCategory category) {
        return specs.findAllByVerifiedCatalogTrueOrderByMakeAscModelAsc().stream()
                .filter(spec -> category == null || spec.getVehicleCategory() == category)
                .map(BatterySpecResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public BatterySpecResponse get(UUID id) {
        return specs.findById(id)
                .map(BatterySpecResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Battery specification"));
    }
}
