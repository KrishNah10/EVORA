package com.evora.backend.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Security settings for the {@code /api/v1} resource server.
 *
 * @param jwt  OpenID Connect access-token validation settings
 * @param cors browser origins allowed to call the API (native mobile clients need none)
 */
@ConfigurationProperties(prefix = "evora.security")
public record EvoraSecurityProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue Cors cors) {

    /**
     * @param jwksUri  provider JWKS endpoint (Keycloak: {@code <issuer>/protocol/openid-connect/certs});
     *                 when blank, every bearer token is rejected (fail closed)
     * @param issuer   expected {@code iss} claim (Keycloak: {@code <base-url>/realms/evora})
     * @param audience value that {@code aud} must contain; the realm's audience mapper adds {@code evora-api}
     */
    public record Jwt(
            String jwksUri,
            String issuer,
            @DefaultValue("evora-api") String audience) {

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
