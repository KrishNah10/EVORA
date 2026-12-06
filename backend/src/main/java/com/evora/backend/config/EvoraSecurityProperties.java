package com.evora.backend.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Security settings for the {@code /api/v1} resource server.
 *
 * @param jwt  Supabase Auth access-token validation settings
 * @param cors browser origins allowed to call the API (native mobile clients need none)
 */
@ConfigurationProperties(prefix = "evora.security")
public record EvoraSecurityProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue Cors cors) {

    /**
     * @param jwksUri  Supabase JWKS endpoint ({@code https://<ref>.supabase.co/auth/v1/.well-known/jwks.json});
     *                 when blank, every bearer token is rejected (fail closed)
     * @param issuer   expected {@code iss} claim ({@code https://<ref>.supabase.co/auth/v1})
     * @param audience expected {@code aud} claim; Supabase issues {@code authenticated} for signed-in users
     */
    public record Jwt(
            String jwksUri,
            String issuer,
            @DefaultValue("authenticated") String audience) {

        public boolean isConfigured() {
            return jwksUri != null && !jwksUri.isBlank();
        }
    }

    /**
     * @param allowedOrigins exact origins (scheme, host and port); empty means no cross-origin access
     */
    public record Cors(@DefaultValue List<String> allowedOrigins) {
    }
}
