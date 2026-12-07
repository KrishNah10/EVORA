package com.evora.backend.dto.spec;

import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.BatteryChemistry;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.VehicleCategory;
import java.math.BigDecimal;
import java.util.UUID;

/** A battery and charging specification from the shared catalog. */
public record BatterySpecResponse(
        UUID id,
        String make,
        String model,
        String variant,
        Short modelYear,
        VehicleCategory vehicleCategory,
        BigDecimal nominalCapacityKwh,
        BigDecimal usableCapacityKwh,
        BigDecimal ratedRangeKm,
        BigDecimal baselineEfficiencyWhPerKm,
        BigDecimal maxAcChargeKw,
        BigDecimal maxDcChargeKw,
        ConnectorType primaryConnectorType,
        ConnectorType secondaryConnectorType,
        BatteryChemistry batteryChemistry,
        BigDecimal nominalVoltageV,
        boolean verifiedCatalog) {

    public static BatterySpecResponse from(VehicleBatterySpec spec) {
        return new BatterySpecResponse(
                spec.getId(),
                spec.getMake(),
                spec.getModel(),
                spec.getVariant(),
                spec.getModelYear(),
                spec.getVehicleCategory(),
                spec.getNominalCapacityKwh(),
                spec.getUsableCapacityKwh(),
                spec.getRatedRangeKm(),
                spec.getBaselineEfficiencyWhPerKm(),
                spec.getMaxAcChargeKw(),
                spec.getMaxDcChargeKw(),
                spec.getPrimaryConnectorType(),
                spec.getSecondaryConnectorType(),
                spec.getBatteryChemistry(),
                spec.getNominalVoltageV(),
                spec.isVerifiedCatalog());
    }
}
