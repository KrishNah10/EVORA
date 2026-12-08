package com.evora.backend.dto.journey;

import com.evora.backend.entity.Journey;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.enums.JourneyStatus;
import com.evora.backend.entity.enums.SocSource;
import io.swagger.v3.oas.annotations.media.Schema;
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
        @Schema(nullable = true) BigDecimal vehicleMinReserveSocPct,
        boolean targetBelowReserveWarning,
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

    public static JourneyResponse from(Journey journey, Vehicle vehicle) {
        BigDecimal reserve = vehicle != null ? vehicle.getMinReserveSocPct() : null;
        boolean belowReserve = reserve != null && journey.getTargetArrivalSocPct().compareTo(reserve) < 0;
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
                reserve,
                belowReserve,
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
