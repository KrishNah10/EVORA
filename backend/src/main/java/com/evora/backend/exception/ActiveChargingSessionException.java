package com.evora.backend.exception;

import java.util.UUID;

/** A vehicle can charge in only one session at a time; {@link #getActiveSessionId()} names the one in progress. */
public class ActiveChargingSessionException extends RuntimeException {

    private final UUID activeSessionId;

    public ActiveChargingSessionException(UUID activeSessionId) {
        super("This vehicle already has a charging session in progress.");
        this.activeSessionId = activeSessionId;
    }

    public UUID getActiveSessionId() {
        return activeSessionId;
    }
}
