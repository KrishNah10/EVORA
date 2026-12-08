package com.evora.backend.dto.station;

import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.ConnectorAvailabilityStatus;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.PowerType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One connector (EVSE) of a station. {@code statusSource} and {@code lastStatusSyncedAt} say where the
 * availability came from and how fresh it is; clients must not present stale or estimated data as live.
 */
public record ConnectorResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String connectorCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) ConnectorType connectorType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) PowerType powerType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) BigDecimal maxPowerKw,
        @Schema(nullable = true) BigDecimal maxVoltageV,
        @Schema(nullable = true) BigDecimal maxAmperageA,
        @Schema(nullable = true) BigDecimal tariffPerKwhInr,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false)
        ConnectorAvailabilityStatus availabilityStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) AvailabilitySource statusSource,
        @Schema(nullable = true) Instant lastStatusSyncedAt) {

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
