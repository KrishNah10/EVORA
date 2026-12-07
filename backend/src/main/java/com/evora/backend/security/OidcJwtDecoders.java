package com.evora.backend.security;

import com.evora.backend.config.EvoraSecurityProperties;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Builds the {@link JwtDecoder} that validates access tokens from the OpenID Connect provider (Keycloak).
 * <p>
 * Only asymmetric keys published on the provider's JWKS endpoint are trusted (RS256, the Keycloak default,
 * and ES256); shared-secret HMAC tokens are never accepted. Beyond signature and {@code exp}/{@code nbf}, a
 * token must carry the configured {@code iss}, an {@code aud} containing the API audience (so ID tokens and
 * tokens minted for other clients are refused), and a UUID {@code sub}, which every ownership check relies on.
 */
public final class OidcJwtDecoders {

    private OidcJwtDecoders() {
    }

    /** Decoder for the configured properties; rejects every token when no JWKS URI is configured. */
    public static JwtDecoder fromProperties(EvoraSecurityProperties.Jwt jwt) {
        if (!jwt.isConfigured()) {
            return token -> {
                throw new BadJwtException("Bearer token validation is not configured");
            };
        }
        if (jwt.issuer() == null || jwt.issuer().isBlank()) {
            throw new IllegalStateException("evora.security.jwt.issuer must be set when jwks-uri is set");
        }
        if (jwt.audience() == null || jwt.audience().isBlank()) {
            throw new IllegalStateException("evora.security.jwt.audience must not be blank");
        }
        JWKSource<SecurityContext> source;
        try {
            source = JWKSourceBuilder.<SecurityContext>create(URI.create(jwt.jwksUri()).toURL()).build();
        } catch (MalformedURLException | IllegalArgumentException e) {
            throw new IllegalStateException("evora.security.jwt.jwks-uri is not a valid URL", e);
        }
        return create(source, jwt.issuer(), jwt.audience());
    }

    /** Decoder for an explicit key source (runtime: the JWKS endpoint; tests: an in-memory key). */
    public static JwtDecoder create(JWKSource<SecurityContext> keys, String issuer, String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys)
                .jwsAlgorithms(algorithms -> {
                    algorithms.add(SignatureAlgorithm.RS256);
                    algorithms.add(SignatureAlgorithm.ES256);
                })
                .build();
        decoder.setJwtValidator(validator(issuer, audience));
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(String issuer, String audience) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        aud -> aud != null && aud.contains(audience)),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, OidcJwtDecoders::isUuid));
    }

    private static boolean isUuid(String value) {
        if (value == null) {
            return false;
        }
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
