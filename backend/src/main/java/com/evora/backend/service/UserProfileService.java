package com.evora.backend.service;

import com.evora.backend.dto.profile.ProfileResponse;
import com.evora.backend.dto.profile.UpdateProfileRequest;
import com.evora.backend.entity.UserProfile;
import com.evora.backend.exception.AccountDeletedException;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.repository.UserProfileRepository;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.time.ZoneId;
import java.util.Currency;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The caller's profile, created lazily on the first authenticated request (the identity provider owns sign-up).
 */
@Service
@DatabaseBacked
public class UserProfileService {

    private final UserProfileRepository profiles;
    private final UserSyncStateRepository syncStates;

    public UserProfileService(UserProfileRepository profiles, UserSyncStateRepository syncStates) {
        this.profiles = profiles;
        this.syncStates = syncStates;
    }

    @Transactional
    public ProfileResponse getOrCreate(AuthenticatedUser user) {
        return ProfileResponse.from(ensureProfile(user));
    }

    /**
     * Returns the caller's profile, inserting it first if needed. Call this before loading any other entity
     * in the same transaction: the insert clears the persistence context.
     *
     * @throws AccountDeletedException if the caller's account was deleted (the profile is never recreated)
     */
    @Transactional
    public UserProfile ensureProfile(AuthenticatedUser user) {
        return profiles.findById(user.id()).orElseGet(() -> {
            profiles.lockSubject(user.id());
            profiles.insertIfAbsent(user.id(), user.displayNameHint());
            return profiles.findById(user.id()).orElseThrow(AccountDeletedException::new);
        });
    }

    @Transactional
    public ProfileResponse update(AuthenticatedUser user, UpdateProfileRequest request) {
        long expectedVersion = RequestValues.requireExpectedSyncVersion(request.expectedSyncVersion());
        UserProfile profile = ensureProfile(user);
        syncStates.lockForUpdate(user.id());
        RequestValues.checkSyncVersion(
                "USER_PROFILE", expectedVersion, profile.getSyncVersion(), () -> ProfileResponse.from(profile));
        if (request.displayName() != null) {
            profile.setDisplayName(request.displayName().strip());
        }
        if (request.preferredDistanceUnit() != null) {
            profile.setPreferredDistanceUnit(request.preferredDistanceUnit());
        }
        if (request.preferredCurrency() != null) {
            profile.setPreferredCurrency(validCurrency(request.preferredCurrency()));
        }
        if (request.timezone() != null) {
            profile.setTimezone(validTimezone(request.timezone()));
        }
        if (request.clientUpdatedAt() != null) {
            profile.setClientUpdatedAt(request.clientUpdatedAt());
        }
        profile.setSyncVersion(profile.getSyncVersion() + 1);
        return ProfileResponse.from(profiles.saveAndFlush(profile));
    }

    private static String validCurrency(String code) {
        try {
            return Currency.getInstance(code).getCurrencyCode();
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("preferredCurrency", "must be an ISO 4217 currency code");
        }
    }

    private static String validTimezone(String zone) {
        if (!ZoneId.getAvailableZoneIds().contains(zone)) {
            throw new InvalidRequestException("timezone", "must be an IANA time zone such as Asia/Kolkata");
        }
        return zone;
    }
}
