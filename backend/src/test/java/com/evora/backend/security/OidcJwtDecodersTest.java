package com.evora.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evora.backend.config.EvoraSecurityProperties;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class OidcJwtDecodersTest {

    private static final String ISSUER = "http://localhost:8081/realms/evora";
    private static final String JWKS = ISSUER + "/protocol/openid-connect/certs";

    @Test
    void withoutJwksUriEveryTokenIsRejected() {
        JwtDecoder decoder = OidcJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt("", "", "evora-api"));
        assertThatThrownBy(() -> decoder.decode("any.token.value")).isInstanceOf(BadJwtException.class);
    }

    @Test
    void jwksUriWithoutIssuerFailsStartup() {
        assertThatThrownBy(() -> OidcJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt(JWKS, " ", "evora-api")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("issuer");
    }

    @Test
    void blankAudienceFailsStartup() {
        assertThatThrownBy(() -> OidcJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt(JWKS, ISSUER, " ")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("audience");
    }

    @Test
    void malformedJwksUriFailsStartup() {
        assertThatThrownBy(() -> OidcJwtDecoders.fromProperties(
                new EvoraSecurityProperties.Jwt("not a url", ISSUER, "evora-api")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void configuredDecoderIsBuiltWithoutContactingTheNetwork() {
        assertThat(OidcJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt(JWKS, ISSUER, "evora-api")))
                .isNotNull();
    }

    @Test
    void displayNameHintUsesStandardClaimsSanitisedAndBounded() {
        UUID id = UUID.randomUUID();
        assertThat(hint(id, Map.of("name", "Asha\u0000\n Menon", "email", "asha@example.test")))
                .isEqualTo("Asha Menon");
        assertThat(hint(id, Map.of("name", "A".repeat(200)))).hasSize(120);
        assertThat(hint(id, Map.of("email", "ravi.k@example.test", "preferred_username", "ravi")))
                .isEqualTo("ravi.k");
        assertThat(hint(id, Map.of("preferred_username", "night-driver"))).isEqualTo("night-driver");
        // Keycloak realms with "email as username" put the address in preferred_username: never show it.
        assertThat(hint(id, Map.of("preferred_username", "ravi@example.test"))).isEqualTo("EVORA Driver");
        assertThat(hint(id, Map.of("email", "@nolocal"))).isEqualTo("EVORA Driver");
        assertThat(hint(id, Map.of("name", List.of("x")))).isEqualTo("EVORA Driver");
    }

    private static String hint(UUID subject, Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("t").header("alg", "RS256").subject(subject.toString());
        claims.forEach(builder::claim);
        return AuthenticatedUser.from(builder.build()).displayNameHint();
    }
}
