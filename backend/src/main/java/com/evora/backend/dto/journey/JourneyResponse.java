package com.evora.backend.dto.journey;

import com.evora.backend.entity.Journey;
import com.evora.backend.entity.enums.JourneyStatus;
import com.evora.backend.entity.enums.SocSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A journey owned by the caller. */
public record JourneyResponse(
        UUID id,
        UUID vehicleId,
        String title,
        String originName,
        BigDecimal originLatitude,
        BigDecimal originLongitude,
        String destinationName,
        BigDecimal destinationLatitude,
        BigDecimal destinationLongitude,
        BigDecimal initialSocPct,
        SocSource initialSocSource,
        BigDecimal targetArrivalSocPct,
        Instant plannedDepartureAt,
        Instant actualStartedAt,
        Instant actualCompletedAt,
        JourneyStatus journeyStatus,
        boolean offlineCreated,
        long syncVersion,
        long changeSeq,
        Instant clientUpdatedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static JourneyResponse from(Journey journey) {
        return new JourneyResponse(
                journey.getId(),
                journey.getVehicleId(),
                journey.getTitle(),
                journey.getOriginName(),
                journey.getOriginLatitude(),
                journey.getOriginLongitude(),
                journey.getDestinationName(),
                journey.getDestinationLatitude(),
                journey.getDestinationLongitude(),
                journey.getInitialSocPct(),
                journey.getInitialSocSource(),
                journey.getTargetArrivalSocPct(),
                journey.getPlannedDepartureAt(),
                journey.getActualStartedAt(),
                journey.getActualCompletedAt(),
                journey.getJourneyStatus(),
                journey.isOfflineCreated(),
                journey.getSyncVersion(),
                journey.getChangeSeq(),
                journey.getClientUpdatedAt(),
                journey.getCreatedAt(),
                journey.getUpdatedAt());
    }
}
