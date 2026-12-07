package com.evora.backend.service;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.spec.BatterySpecResponse;
import com.evora.backend.dto.spec.BatterySpecSourceResponse;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.VehicleBatterySpecSource;
import com.evora.backend.entity.enums.VehicleCategory;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.repository.VehicleBatterySpecSourceRepository;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only access to the shared battery specification catalog.
 * <p>
 * The API offers no way to create specifications: {@code vehicle_battery_specs} has no owner column, so a
 * user-created row would be visible to and referenced by everyone. Catalog curation is an operator task done
 * through reviewed Flyway migrations (V7 holds the Tata Motors and Mahindra catalogue).
 */
@Service
@DatabaseBacked
public class BatterySpecService {

    /** Make, model, then generation in launch order, then pack size: every pack of a model is listed together. */
    private static final Comparator<VehicleBatterySpec> CATALOG_ORDER = Comparator
            .comparing((VehicleBatterySpec spec) -> spec.getMake().toLowerCase(Locale.ROOT))
            .thenComparing(spec -> spec.getModel().toLowerCase(Locale.ROOT))
            .thenComparing(VehicleBatterySpec::getLaunchedOn, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder()))
            .thenComparing(VehicleBatterySpec::getGeneration, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(VehicleBatterySpec::getNominalCapacityKwh)
            .thenComparing(spec -> spec.getDriveLayout() == null ? "" : spec.getDriveLayout().name());

    private final VehicleBatterySpecRepository specs;
    private final VehicleBatterySpecSourceRepository sources;

    public BatterySpecService(VehicleBatterySpecRepository specs, VehicleBatterySpecSourceRepository sources) {
        this.specs = specs;
        this.sources = sources;
    }

    /**
     * Verified catalog entries, optionally narrowed by vehicle category, make and model (exact,
     * case-insensitive). Every battery variant of a model is a separate entry.
     */
    @Transactional(readOnly = true)
    public List<BatterySpecResponse> catalog(VehicleCategory category, String make, String model) {
        List<VehicleBatterySpec> matching = specs.findAllByVerifiedCatalogTrueOrderByMakeAscModelAsc().stream()
                .filter(spec -> category == null || spec.getVehicleCategory() == category)
                .filter(spec -> make == null || make.isBlank() || spec.getMake().equalsIgnoreCase(make.strip()))
                .filter(spec -> model == null || model.isBlank() || spec.getModel().equalsIgnoreCase(model.strip()))
                .sorted(CATALOG_ORDER)
                .toList();
        if (matching.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<BatterySpecSourceResponse>> bySpec = sources
                .findAllByBatterySpecIdInOrderByPublishedOnAscSourceUrlAsc(
                        matching.stream().map(VehicleBatterySpec::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(VehicleBatterySpecSource::getBatterySpecId,
                        Collectors.mapping(BatterySpecSourceResponse::from, Collectors.toList())));
        return matching.stream()
                .map(spec -> BatterySpecResponse.from(spec, bySpec.getOrDefault(spec.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public BatterySpecResponse get(UUID id) {
        VehicleBatterySpec spec = specs.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Battery specification"));
        return BatterySpecResponse.from(spec, sources.findAllByBatterySpecIdOrderByPublishedOnAscSourceUrlAsc(id)
                .stream().map(BatterySpecSourceResponse::from).toList());
    }
}
