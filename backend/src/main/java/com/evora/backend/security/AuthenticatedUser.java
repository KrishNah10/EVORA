package com.evora.backend.security;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The caller identified by a validated Supabase access token.
 * <p>
 * {@code id} comes only from the token {@code sub} ({@code auth.users.id}); request bodies and parameters
 * are never trusted to supply or override it.
 *
 * @param id              Supabase Auth user id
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

    private static String displayNameHint(Jwt jwt) {
        Object metadata = jwt.getClaims().get("user_metadata");
        if (metadata instanceof Map<?, ?> map) {
            for (String key : new String[] {"full_name", "name"}) {
                String candidate = sanitize(map.get(key));
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        String email = sanitize(jwt.getClaims().get("email"));
        int at = email.indexOf('@');
        String local = at > 0 ? email.substring(0, at) : "";
        return local.isEmpty() ? DEFAULT_DISPLAY_NAME : local;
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
