package com.evora.backend.dto.profile;

import com.evora.backend.entity.UserProfile;
import com.evora.backend.entity.enums.DistanceUnit;
import java.time.Instant;
import java.util.UUID;

/** The caller's EVORA profile. {@code id} equals the identity provider user id (JWT {@code sub}). */
public record ProfileResponse(
        UUID id,
        String displayName,
        DistanceUnit preferredDistanceUnit,
        String preferredCurrency,
        String timezone,
        long syncVersion,
        long changeSeq,
        Instant clientUpdatedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static ProfileResponse from(UserProfile profile) {
        return new ProfileResponse(
                profile.getId(),
                profile.getDisplayName(),
                profile.getPreferredDistanceUnit(),
                profile.getPreferredCurrency(),
                profile.getTimezone(),
                profile.getSyncVersion(),
                profile.getChangeSeq(),
                profile.getClientUpdatedAt(),
                profile.getCreatedAt(),
                profile.getUpdatedAt());
    }
}
