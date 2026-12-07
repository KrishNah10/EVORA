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

class SupabaseJwtDecodersTest {

    @Test
    void withoutJwksUriEveryTokenIsRejected() {
        JwtDecoder decoder = SupabaseJwtDecoders.fromProperties(
                new EvoraSecurityProperties.Jwt("", "", "authenticated"));
        assertThatThrownBy(() -> decoder.decode("any.token.value")).isInstanceOf(BadJwtException.class);
    }

    @Test
    void jwksUriWithoutIssuerFailsStartup() {
        assertThatThrownBy(() -> SupabaseJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt(
                "https://example.supabase.co/auth/v1/.well-known/jwks.json", " ", "authenticated")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("issuer");
    }

    @Test
    void malformedJwksUriFailsStartup() {
        assertThatThrownBy(() -> SupabaseJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt(
                "not a url", "https://example.supabase.co/auth/v1", "authenticated")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void configuredDecoderIsBuiltWithoutContactingTheNetwork() {
        assertThat(SupabaseJwtDecoders.fromProperties(new EvoraSecurityProperties.Jwt(
                "https://example.supabase.co/auth/v1/.well-known/jwks.json",
                "https://example.supabase.co/auth/v1", "authenticated"))).isNotNull();
    }

    @Test
    void displayNameHintIsSanitisedAndBounded() {
        UUID id = UUID.randomUUID();
        String longName = "A".repeat(200);
        assertThat(AuthenticatedUser.from(jwt(id, Map.of("user_metadata", Map.of("full_name", "Asha\u0000\n Menon"))))
                .displayNameHint()).isEqualTo("Asha Menon");
        assertThat(AuthenticatedUser.from(jwt(id, Map.of("user_metadata", Map.of("name", longName))))
                .displayNameHint()).hasSize(120);
        assertThat(AuthenticatedUser.from(jwt(id, Map.of("email", "@nolocal"))).displayNameHint())
                .isEqualTo("EVORA Driver");
        assertThat(AuthenticatedUser.from(jwt(id, Map.of("user_metadata", List.of("x")))).displayNameHint())
                .isEqualTo("EVORA Driver");
    }

    private static Jwt jwt(UUID subject, Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("t").header("alg", "ES256").subject(subject.toString());
        claims.forEach(builder::claim);
        return builder.build();
    }
}
