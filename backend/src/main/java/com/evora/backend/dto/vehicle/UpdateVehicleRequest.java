package com.evora.backend.dto.vehicle;

import com.evora.backend.entity.enums.TelemetryCapability;
import com.evora.backend.entity.enums.VehicleStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Partial vehicle update. A {@code null} or absent field is left unchanged. For the optional text fields
 * {@code registrationNumber}, {@code vin} and {@code telemetryProvider}, an empty string clears the value.
 */
public record UpdateVehicleRequest(
        @NotNull @Min(1) Long expectedSyncVersion,
        UUID batterySpecId,
        @Size(min = 1, max = 80) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String nickname,
        @Size(max = 20) String registrationNumber,
        @Size(max = 32) @Pattern(regexp = "^[A-Za-z0-9]*$", message = "must contain only letters and digits")
        String vin,
        TelemetryCapability telemetryCapability,
        @Size(max = 60) String telemetryProvider,
        @DecimalMin("0.00") @DecimalMax("50.00") @Digits(integer = 3, fraction = 2) BigDecimal minReserveSocPct,
        @DecimalMin("50.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal targetChargeSocPct,
        Boolean defaultVehicle,
        VehicleStatus vehicleStatus,
        Instant clientUpdatedAt) {
}
