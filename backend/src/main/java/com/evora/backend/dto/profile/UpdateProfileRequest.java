package com.evora.backend.dto.profile;

import com.evora.backend.entity.enums.DistanceUnit;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * Partial profile update: {@code null} (or an absent field) leaves the value unchanged.
 *
 * @param timezone IANA zone id such as {@code Asia/Kolkata}; validated by the service
 */
public record UpdateProfileRequest(
        @NotNull @Min(1) Long expectedSyncVersion,
        @Size(min = 1, max = 120) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String displayName,
        DistanceUnit preferredDistanceUnit,
        @Pattern(regexp = "^[A-Z]{3}$", message = "must be an ISO 4217 code such as INR") String preferredCurrency,
        @Size(min = 1, max = 64) String timezone,
        Instant clientUpdatedAt) {
}
