package com.evora.backend.dto.journey;

import com.evora.backend.entity.enums.JourneyStatus;
import com.evora.backend.entity.enums.SocSource;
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
 * Partial update; {@code null} leaves a field unchanged and {@code ""} clears {@code title}.
 * <p>
 * The trip plan (vehicle, origin, destination, state of charge, planned departure) can change only while the
 * journey is {@code PLANNED}. {@code journeyStatus} moves through the allowed transitions only; the start and
 * completion times are recorded automatically unless the client supplies the times it observed offline.
 */
public record UpdateJourneyRequest(
        @NotNull @Min(1) Long expectedSyncVersion,
        @Size(max = 160) String title,
        UUID vehicleId,
        @Size(max = 180) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String originName,
        @DecimalMin("-90") @DecimalMax("90") BigDecimal originLatitude,
        @DecimalMin("-180") @DecimalMax("180") BigDecimal originLongitude,
        @Size(max = 180) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String destinationName,
        @DecimalMin("-90") @DecimalMax("90") BigDecimal destinationLatitude,
        @DecimalMin("-180") @DecimalMax("180") BigDecimal destinationLongitude,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal initialSocPct,
        SocSource initialSocSource,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal targetArrivalSocPct,
        Instant plannedDepartureAt,
        JourneyStatus journeyStatus,
        Instant actualStartedAt,
        Instant actualCompletedAt,
        Instant clientUpdatedAt) {
}
