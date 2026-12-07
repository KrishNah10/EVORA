package com.evora.backend.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Issues Supabase-shaped ES256 access tokens signed by an in-memory key, for tests only.
 * <p>
 * {@link #keys()} publishes the matching public key the way the Supabase JWKS endpoint does, so tests exercise
 * the production decoder ({@code SupabaseJwtDecoders.create}) with real signature verification.
 */
public final class TestJwt {

    public static final String ISSUER = "https://evora-test.supabase.co/auth/v1";
    public static final String AUDIENCE = "authenticated";
    private static final String KEY_ID = "evora-test-key";

    private static final ECKey SIGNING_KEY = generate(KEY_ID);
    /** An attacker's key that reuses the trusted key id. */
    private static final ECKey FOREIGN_KEY = generate(KEY_ID);

    private TestJwt() {
    }

    public static JWKSource<SecurityContext> keys() {
        return new ImmutableJWKSet<>(new JWKSet(SIGNING_KEY.toPublicJWK()));
    }

    public static Builder forUser(UUID userId) {
        return new Builder().subject(userId.toString());
    }

    private static ECKey generate(String keyId) {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID(keyId).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Builder with valid Supabase defaults; each setter breaks or changes one property. */
    public static final class Builder {
        private final Map<String, Object> claims = new LinkedHashMap<>();
        private Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));
        private ECKey key = SIGNING_KEY;

        private Builder() {
            claims.put("iss", ISSUER);
            claims.put("aud", AUDIENCE);
            claims.put("role", "authenticated");
        }

        public Builder subject(String subject) {
            return claim("sub", subject);
        }

        public Builder issuer(String issuer) {
            return claim("iss", issuer);
        }

        public Builder audience(String audience) {
            return claim("aud", audience);
        }

        public Builder role(String role) {
            return claim("role", role);
        }

        public Builder email(String email) {
            return claim("email", email);
        }

        public Builder fullName(String fullName) {
            return claim("user_metadata", Map.of("full_name", fullName));
        }

        public Builder expiresAt(Instant instant) {
            this.expiresAt = instant;
            return this;
        }

        public Builder signedWithForeignKey() {
            this.key = FOREIGN_KEY;
            return this;
        }

        public Builder claim(String name, Object value) {
            if (value == null) {
                claims.remove(name);
            } else {
                claims.put(name, value);
            }
            return this;
        }

        public String sign() {
            JWTClaimsSet.Builder body = new JWTClaimsSet.Builder()
                    .issueTime(Date.from(Instant.now().minusSeconds(5)))
                    .expirationTime(Date.from(expiresAt));
            claims.forEach(body::claim);
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).type(JOSEObjectType.JWT).build(),
                    body.build());
            try {
                jwt.sign(new ECDSASigner(key));
            } catch (JOSEException e) {
                throw new IllegalStateException(e);
            }
            return jwt.serialize();
        }

        public String bearer() {
            return "Bearer " + sign();
        }
    }
}
