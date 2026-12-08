package com.evora.backend.dto.vehicle;

import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.enums.TelemetryCapability;
import com.evora.backend.entity.enums.VehicleStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A vehicle owned by the caller. */
public record VehicleResponse(
        UUID id,
        UUID batterySpecId,
        String nickname,
        String registrationNumber,
        String vin,
        TelemetryCapability telemetryCapability,
        String telemetryProvider,
        BigDecimal minReserveSocPct,
        BigDecimal targetChargeSocPct,
        boolean defaultVehicle,
        VehicleStatus vehicleStatus,
        long syncVersion,
        long changeSeq,
        Instant clientUpdatedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static VehicleResponse from(Vehicle vehicle) {
        return new VehicleResponse(
                vehicle.getId(),
                vehicle.getBatterySpecId(),
                vehicle.getNickname(),
                vehicle.getRegistrationNumber(),
                vehicle.getVin(),
                vehicle.getTelemetryCapability(),
                vehicle.getTelemetryProvider(),
                vehicle.getMinReserveSocPct(),
                vehicle.getTargetChargeSocPct(),
                vehicle.isDefaultVehicle(),
                vehicle.getVehicleStatus(),
                vehicle.getSyncVersion(),
                vehicle.getChangeSeq(),
                vehicle.getClientUpdatedAt(),
                vehicle.getCreatedAt(),
                vehicle.getUpdatedAt());
    }
}
