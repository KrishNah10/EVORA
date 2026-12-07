package com.evora.backend.security;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.exception.AccountDeletedException;
import com.evora.backend.service.AccountDeletionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuses every API request from a subject whose account was deleted (403 problem), so an access token issued
 * before {@code DELETE /api/v1/me} cannot read data or recreate the profile while it is still unexpired.
 * A repeated {@code DELETE /api/v1/me} is let through: it is idempotent and reports the original deletion.
 */
@Component
@DatabaseBacked
public class DeletedAccountGuard implements HandlerInterceptor {

    static final String ACCOUNT_PATH = "/api/v1/me";

    private final AccountDeletionService accounts;

    public DeletedAccountGuard(AccountDeletionService accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.GET.matches(request.getMethod()) && isPublicGetUri(request.getRequestURI())) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            return true;
        }
        if (HttpMethod.DELETE.matches(request.getMethod()) && ACCOUNT_PATH.equals(request.getRequestURI())) {
            return true;
        }
        if (accounts.isDeleted(UUID.fromString(jwt.getSubject()))) {
            throw new AccountDeletedException();
        }
        return true;
    }

    private static boolean isPublicGetUri(String uri) {
        return "/api/v1/health".equals(uri)
                || "/api/v1/battery-specs".equals(uri)
                || uri.startsWith("/api/v1/battery-specs/")
                || "/api/v1/stations".equals(uri)
                || uri.startsWith("/api/v1/stations/");
    }
}
