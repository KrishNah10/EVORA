package com.evora.backend.dto;

/**
 * Response payload for the application health endpoint.
 *
 * @param status operational status of the backend service
 * @param application configured application display name
 */
public record HealthResponse(String status, String application) {
}
