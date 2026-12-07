package com.evora.backend.dto.session;

import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A charging session of one of the caller's vehicles. */
public record ChargingSessionResponse(
        UUID id,
        UUID vehicleId,
        UUID journeyId,
        UUID stationId,
        UUID connectorId,
        String adHocLocationName,
        ChargingSessionStatus sessionStatus,
        ChargingDataSource dataSource,
        Instant startedAt,
        Instant endedAt,
        BigDecimal startSocPct,
        BigDecimal endSocPct,
        BigDecimal energyDeliveredKwh,
        BigDecimal peakPowerKw,
        BigDecimal totalCostInr,
        long syncVersion,
        long changeSeq,
        Instant clientUpdatedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static ChargingSessionResponse from(ChargingSession session) {
        return new ChargingSessionResponse(
                session.getId(),
                session.getVehicleId(),
                session.getJourneyId(),
                session.getStationId(),
                session.getConnectorId(),
                session.getAdHocLocationName(),
                session.getSessionStatus(),
                session.getDataSource(),
                session.getStartedAt(),
                session.getEndedAt(),
                session.getStartSocPct(),
                session.getEndSocPct(),
                session.getEnergyDeliveredKwh(),
                session.getPeakPowerKw(),
                session.getTotalCostInr(),
                session.getSyncVersion(),
                session.getChangeSeq(),
                session.getClientUpdatedAt(),
                session.getCreatedAt(),
                session.getUpdatedAt());
    }
}
