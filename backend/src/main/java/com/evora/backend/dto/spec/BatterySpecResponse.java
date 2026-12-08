package com.evora.backend.dto.spec;

import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.BatteryChemistry;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.DriveLayout;
import com.evora.backend.entity.enums.VehicleCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A battery and charging specification from the shared catalog.
 * <p>
 * A {@code null} value means the manufacturer does not publish it; nothing is estimated. {@code
 * nominalCapacityKwh} is the capacity as stated by the manufacturer, and {@code ratedRangeKm} is only meaningful
 * together with {@code rangeTestCycle}. {@code sources} lists the manufacturer documents behind the values.
 */
public record BatterySpecResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String make,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String model,
        @Schema(nullable = true) String generation,
        @Schema(nullable = true) String variant,
        @Schema(nullable = true) String variantNames,
        @Schema(nullable = true) Short modelYear,
        @Schema(nullable = true) LocalDate launchedOn,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) VehicleCategory vehicleCategory,
        @Schema(nullable = true) DriveLayout driveLayout,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) BigDecimal nominalCapacityKwh,
        @Schema(nullable = true) BigDecimal usableCapacityKwh,
        @Schema(nullable = true) BigDecimal ratedRangeKm,
        @Schema(nullable = true) String rangeTestCycle,
        @Schema(nullable = true) BigDecimal baselineEfficiencyWhPerKm,
        @Schema(nullable = true) BigDecimal maxAcChargeKw,
        @Schema(nullable = true) BigDecimal maxDcChargeKw,
        @Schema(nullable = true) ConnectorType primaryConnectorType,
        @Schema(nullable = true) ConnectorType secondaryConnectorType,
        @Schema(nullable = true) BatteryChemistry batteryChemistry,
        @Schema(nullable = true) BigDecimal nominalVoltageV,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) boolean verifiedCatalog,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false)
        List<BatterySpecSourceResponse> sources) {

    public static BatterySpecResponse from(VehicleBatterySpec spec, List<BatterySpecSourceResponse> sources) {
        return new BatterySpecResponse(
                spec.getId(),
                spec.getMake(),
                spec.getModel(),
                spec.getGeneration(),
                spec.getVariant(),
                spec.getVariantNames(),
                spec.getModelYear(),
                spec.getLaunchedOn(),
                spec.getVehicleCategory(),
                spec.getDriveLayout(),
                spec.getNominalCapacityKwh(),
                spec.getUsableCapacityKwh(),
                spec.getRatedRangeKm(),
                spec.getRangeTestCycle(),
                spec.getBaselineEfficiencyWhPerKm(),
                spec.getMaxAcChargeKw(),
                spec.getMaxDcChargeKw(),
                spec.getPrimaryConnectorType(),
                spec.getSecondaryConnectorType(),
                spec.getBatteryChemistry(),
                spec.getNominalVoltageV(),
                spec.isVerifiedCatalog(),
                List.copyOf(sources));
    }
}
