package com.evora.backend.exception;

/**
 * Thrown when a client-generated resource ID conflicts with an existing resource belonging to
 * another user or created with a different payload. Always produces a generic 409 without
 * cross-tenant disclosure.
 */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException() {
        super("The request conflicts with existing data.");
    }
}
