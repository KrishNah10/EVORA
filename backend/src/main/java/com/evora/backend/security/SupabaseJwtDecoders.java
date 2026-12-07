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
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Builds the {@link JwtDecoder} that validates Supabase Auth access tokens.
 * <p>
 * Only asymmetric signing keys published on the project's JWKS endpoint are trusted (ES256, the Supabase
 * default, and RS256). The legacy shared HS256 secret is deliberately not supported. Beyond signature and
 * {@code exp}/{@code nbf}, a token must carry the configured {@code iss} and {@code aud}, {@code role =
 * authenticated}, and a UUID {@code sub} (the {@code auth.users.id} that every ownership check relies on).
 */
public final class SupabaseJwtDecoders {

    static final String ROLE_CLAIM = "role";
    static final String AUTHENTICATED_ROLE = "authenticated";

    private SupabaseJwtDecoders() {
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
        JWKSource<SecurityContext> source;
        try {
            source = JWKSourceBuilder.<SecurityContext>create(URI.create(jwt.jwksUri()).toURL()).build();
        } catch (MalformedURLException | IllegalArgumentException e) {
            throw new IllegalStateException("evora.security.jwt.jwks-uri is not a valid URL", e);
        }
        return create(source, jwt.issuer(), jwt.audience());
    }

    /** Decoder for an explicit key source (production: the JWKS endpoint; tests: an in-memory key). */
    public static JwtDecoder create(JWKSource<SecurityContext> keys, String issuer, String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys)
                .jwsAlgorithms(algorithms -> {
                    algorithms.add(SignatureAlgorithm.ES256);
                    algorithms.add(SignatureAlgorithm.RS256);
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
                new JwtClaimValidator<String>(ROLE_CLAIM, AUTHENTICATED_ROLE::equals),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, SupabaseJwtDecoders::isUuid));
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
