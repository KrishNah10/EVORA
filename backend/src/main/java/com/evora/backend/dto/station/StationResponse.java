package com.evora.backend.dto.station;

import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.StationAccessType;
import com.evora.backend.entity.enums.StationExternalSource;
import com.evora.backend.entity.enums.StationOperationalStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A charging station from the shared catalog, with all of its connectors. */
public record StationResponse(
        UUID id,
        String name,
        String operatorName,
        BigDecimal latitude,
        BigDecimal longitude,
        String addressLine,
        String city,
        String state,
        String postalCode,
        String countryCode,
        StationAccessType accessType,
        StationOperationalStatus operationalStatus,
        Boolean open24x7,
        AvailabilitySource availabilitySource,
        Instant lastStatusSyncedAt,
        StationExternalSource externalSource,
        List<ConnectorResponse> connectors,
        Instant updatedAt) {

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
