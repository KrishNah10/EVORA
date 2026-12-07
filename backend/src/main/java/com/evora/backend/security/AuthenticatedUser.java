package com.evora.backend.security;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The caller identified by a validated OpenID Connect access token.
 * <p>
 * {@code id} comes only from the token {@code sub}; request bodies and parameters are never trusted to
 * supply or override it.
 *
 * @param id              identity provider user id (Keycloak user id)
 * @param displayNameHint name suggested by the token, used only when the profile is first created
 */
public record AuthenticatedUser(UUID id, String displayNameHint) {

    static final int MAX_DISPLAY_NAME = 120;
    static final String DEFAULT_DISPLAY_NAME = "EVORA Driver";

    public AuthenticatedUser {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayNameHint, "displayNameHint");
    }

    public static AuthenticatedUser from(Jwt jwt) {
        return new AuthenticatedUser(UUID.fromString(jwt.getSubject()), displayNameHint(jwt));
    }

    /**
     * Standard OIDC claims: {@code name}, then the local part of {@code email}, then {@code
     * preferred_username} unless it is an e-mail address (never expose a full address as a name).
     */
    private static String displayNameHint(Jwt jwt) {
        Map<String, Object> claims = jwt.getClaims();
        String name = sanitize(claims.get("name"));
        if (!name.isEmpty()) {
            return name;
        }
        String email = sanitize(claims.get("email"));
        int at = email.indexOf('@');
        String local = at > 0 ? email.substring(0, at) : "";
        if (!local.isEmpty()) {
            return local;
        }
        String username = sanitize(claims.get("preferred_username"));
        return username.isEmpty() || username.contains("@") ? DEFAULT_DISPLAY_NAME : username;
    }

    private static String sanitize(Object value) {
        if (!(value instanceof String text)) {
            return "";
        }
        String cleaned = text.codePoints()
                .filter(cp -> !Character.isISOControl(cp))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .strip();
        if (cleaned.codePointCount(0, cleaned.length()) > MAX_DISPLAY_NAME) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_DISPLAY_NAME)).strip();
        }
        return cleaned;
    }
}
