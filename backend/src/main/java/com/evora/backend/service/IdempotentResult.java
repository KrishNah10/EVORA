package com.evora.backend.service;

/**
 * Outcome of an idempotent resource creation.
 *
 * @param body   created or replayed resource DTO
 * @param replay {@code true} when an identical retry returned an existing resource ({@code 200 OK})
 */
public record IdempotentResult<T>(T body, boolean replay) {

    public static <T> IdempotentResult<T> created(T body) {
        return new IdempotentResult<>(body, false);
    }

    public static <T> IdempotentResult<T> replay(T body) {
        return new IdempotentResult<>(body, true);
    }
}
