package com.evora.backend.exception;

/**
 * Thrown when the same owner replays or re-submits a client-generated resource ID that was
 * previously deleted ({@code 410 Gone}).
 */
public class ResourceDeletedException extends RuntimeException {

    public ResourceDeletedException() {
        super("This resource was deleted and cannot be recreated with the same ID.");
    }
}
