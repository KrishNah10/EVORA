package com.evora.backend.dto.station;

import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.StationAccessType;
import com.evora.backend.entity.enums.StationExternalSource;
import com.evora.backend.entity.enums.StationOperationalStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A charging station from the shared catalog, with all of its connectors. */
public record StationResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String name,
        @Schema(nullable = true) String operatorName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) BigDecimal latitude,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) BigDecimal longitude,
        @Schema(nullable = true) String addressLine,
        @Schema(nullable = true) String city,
        @Schema(nullable = true) String state,
        @Schema(nullable = true) String postalCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String countryCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) StationAccessType accessType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false)
        StationOperationalStatus operationalStatus,
        @Schema(nullable = true) Boolean open24x7,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) AvailabilitySource availabilitySource,
        @Schema(nullable = true) Instant lastStatusSyncedAt,
        @Schema(nullable = true) StationExternalSource externalSource,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) List<ConnectorResponse> connectors,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) Instant updatedAt) {

    public static StationResponse from(ChargingStation station, List<ConnectorResponse> connectors) {
        return new StationResponse(
                station.getId(),
                station.getName(),
                station.getOperatorName(),
                station.getLatitude(),
                station.getLongitude(),
                station.getAddressLine(),
                station.getCity(),
                station.getState(),
                station.getPostalCode(),
                station.getCountryCode(),
                station.getAccessType(),
                station.getOperationalStatus(),
                station.getOpen24x7(),
                station.getAvailabilitySource(),
                station.getLastStatusSyncedAt(),
                station.getExternalSource(),
                connectors,
                station.getUpdatedAt());
    }
}
