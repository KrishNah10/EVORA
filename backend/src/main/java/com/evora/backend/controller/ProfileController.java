package com.evora.backend.controller;

import com.evora.backend.dto.profile.AccountDeletionResponse;
import com.evora.backend.dto.profile.ProfileResponse;
import com.evora.backend.dto.profile.UpdateProfileRequest;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.AccountDeletionService;
import com.evora.backend.service.UserProfileService;
import jakarta.validation.Valid;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The authenticated caller's profile. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/me")
public class ProfileController {

    private final UserProfileService profiles;
    private final AccountDeletionService accountDeletion;

    public ProfileController(UserProfileService profiles, AccountDeletionService accountDeletion) {
        this.profiles = profiles;
        this.accountDeletion = accountDeletion;
    }

    /** Returns the caller's profile, creating it on the first call after sign-up. */
    @GetMapping
    public ProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
        return profiles.getOrCreate(AuthenticatedUser.from(jwt));
    }

    @PatchMapping
    public ProfileResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
        return profiles.update(AuthenticatedUser.from(jwt), request);
    }

    /**
     * Permanently erases the caller's EVORA data: profile, vehicles, journeys, routes, charging sessions and
     * battery readings. Requires {@code confirm=true}. The Keycloak sign-in account is deleted separately by the
     * client (see {@link AccountDeletionResponse}). Repeating the request is harmless.
     */
    @DeleteMapping
    public AccountDeletionResponse delete(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "confirm", required = false) Boolean confirm) {
        if (!Boolean.TRUE.equals(confirm)) {
            throw new InvalidRequestException("confirm", "must be true to delete the account and all its data");
        }
        return accountDeletion.deleteAccount(AuthenticatedUser.from(jwt));
    }
}
