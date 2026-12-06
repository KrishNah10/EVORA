package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.ConnectorAvailabilityStatus;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.PowerType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * EVSE/connector belonging to a {@link ChargingStation}.
 * <p>Maps {@code evora.charging_connectors} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "charging_connectors", schema = "evora")
public class ChargingConnector extends BaseEntity {

    @Column(name = "station_id", nullable = false, updatable = false)
    private UUID stationId;

    @Column(name = "connector_code", nullable = false, length = 40)
    private String connectorCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "connector_type", nullable = false, length = 32)
    private ConnectorType connectorType;

    @Enumerated(EnumType.STRING)
    @Column(name = "power_type", nullable = false, length = 16)
    private PowerType powerType;

    @Column(name = "max_power_kw", nullable = false, precision = 7, scale = 2)
    private BigDecimal maxPowerKw;

    @Column(name = "max_voltage_v", precision = 6, scale = 2)
    private BigDecimal maxVoltageV;

    @Column(name = "max_amperage_a", precision = 6, scale = 2)
    private BigDecimal maxAmperageA;

    @Column(name = "tariff_per_kwh_inr", precision = 8, scale = 2)
    private BigDecimal tariffPerKwhInr;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability_status", nullable = false, length = 24)
    private ConnectorAvailabilityStatus availabilityStatus = ConnectorAvailabilityStatus.UNKNOWN;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_source", nullable = false, length = 24)
    private AvailabilitySource statusSource = AvailabilitySource.ESTIMATED;

    @Column(name = "last_status_synced_at")
    private Instant lastStatusSyncedAt;

    protected ChargingConnector() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public ChargingConnector(UUID id) {
        super(id);
    }

    public UUID getStationId() {
        return stationId;
    }

    public void setStationId(UUID stationId) {
        this.stationId = stationId;
    }

    public String getConnectorCode() {
        return connectorCode;
    }

    public void setConnectorCode(String connectorCode) {
        this.connectorCode = connectorCode;
    }

    public ConnectorType getConnectorType() {
        return connectorType;
    }

    public void setConnectorType(ConnectorType connectorType) {
        this.connectorType = connectorType;
    }

    public PowerType getPowerType() {
        return powerType;
    }

    public void setPowerType(PowerType powerType) {
        this.powerType = powerType;
    }

    public BigDecimal getMaxPowerKw() {
        return maxPowerKw;
    }

    public void setMaxPowerKw(BigDecimal maxPowerKw) {
        this.maxPowerKw = maxPowerKw;
    }

    public BigDecimal getMaxVoltageV() {
        return maxVoltageV;
    }

    public void setMaxVoltageV(BigDecimal maxVoltageV) {
        this.maxVoltageV = maxVoltageV;
    }

    public BigDecimal getMaxAmperageA() {
        return maxAmperageA;
    }

    public void setMaxAmperageA(BigDecimal maxAmperageA) {
        this.maxAmperageA = maxAmperageA;
    }

    public BigDecimal getTariffPerKwhInr() {
        return tariffPerKwhInr;
    }

    public void setTariffPerKwhInr(BigDecimal tariffPerKwhInr) {
        this.tariffPerKwhInr = tariffPerKwhInr;
    }

    public ConnectorAvailabilityStatus getAvailabilityStatus() {
        return availabilityStatus;
    }

    public void setAvailabilityStatus(ConnectorAvailabilityStatus availabilityStatus) {
        this.availabilityStatus = availabilityStatus;
    }

    public AvailabilitySource getStatusSource() {
        return statusSource;
    }

    public void setStatusSource(AvailabilitySource statusSource) {
        this.statusSource = statusSource;
    }

    public Instant getLastStatusSyncedAt() {
        return lastStatusSyncedAt;
    }

    public void setLastStatusSyncedAt(Instant lastStatusSyncedAt) {
        this.lastStatusSyncedAt = lastStatusSyncedAt;
    }
}
