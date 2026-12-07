package com.evora.backend.exception;

/**
 * The requested resource does not exist or is not owned by the caller. Both cases deliberately map to the
 * same 404 response so the API never reveals other users' record ids.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String resource) {
        super(resource + " not found");
    }
}
