package com.evora.backend.dto.station;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Result of a bounding-box search.
 *
 * @param truncated {@code true} when more stations matched than {@code limit}; the client should zoom in or
 *                  split the box rather than assume it has every station
 */
public record StationSearchResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) List<StationResponse> stations,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) boolean truncated) {
}
