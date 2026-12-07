package com.evora.backend.exception;

/**
 * A syntactically valid request that breaks a business rule. The message is returned to the client, so it
 * must never contain internal details.
 *
 * @see ApiExceptionHandler
 */
public class InvalidRequestException extends RuntimeException {

    private final String field;

    public InvalidRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
