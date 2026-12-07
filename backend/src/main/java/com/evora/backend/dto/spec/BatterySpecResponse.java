package com.evora.backend.dto.spec;

import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.BatteryChemistry;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.DriveLayout;
import com.evora.backend.entity.enums.VehicleCategory;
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
        UUID id,
        String make,
        String model,
        String generation,
        String variant,
        String variantNames,
        Short modelYear,
        LocalDate launchedOn,
        VehicleCategory vehicleCategory,
        DriveLayout driveLayout,
        BigDecimal nominalCapacityKwh,
        BigDecimal usableCapacityKwh,
        BigDecimal ratedRangeKm,
        String rangeTestCycle,
        BigDecimal baselineEfficiencyWhPerKm,
        BigDecimal maxAcChargeKw,
        BigDecimal maxDcChargeKw,
        ConnectorType primaryConnectorType,
        ConnectorType secondaryConnectorType,
        BatteryChemistry batteryChemistry,
        BigDecimal nominalVoltageV,
        boolean verifiedCatalog,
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
