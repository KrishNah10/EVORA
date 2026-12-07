package com.evora.backend.dto.station;

import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.ConnectorAvailabilityStatus;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.PowerType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One connector (EVSE) of a station. {@code statusSource} and {@code lastStatusSyncedAt} say where the
 * availability came from and how fresh it is; clients must not present stale or estimated data as live.
 */
public record ConnectorResponse(
        UUID id,
        String connectorCode,
        ConnectorType connectorType,
        PowerType powerType,
        BigDecimal maxPowerKw,
        BigDecimal maxVoltageV,
        BigDecimal maxAmperageA,
        BigDecimal tariffPerKwhInr,
        ConnectorAvailabilityStatus availabilityStatus,
        AvailabilitySource statusSource,
        Instant lastStatusSyncedAt) {

    public static ConnectorResponse from(ChargingConnector connector) {
        return new ConnectorResponse(
                connector.getId(),
                connector.getConnectorCode(),
                connector.getConnectorType(),
                connector.getPowerType(),
                connector.getMaxPowerKw(),
                connector.getMaxVoltageV(),
                connector.getMaxAmperageA(),
                connector.getTariffPerKwhInr(),
                connector.getAvailabilityStatus(),
                connector.getStatusSource(),
                connector.getLastStatusSyncedAt());
    }
}
