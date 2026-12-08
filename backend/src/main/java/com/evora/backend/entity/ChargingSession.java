package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.ChargingSessionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Charging event of an owned vehicle, optionally linked to an owned journey, a station and a connector.
 * <p>Maps {@code evora.charging_sessions} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "charging_sessions", schema = "evora")
public class ChargingSession extends SyncableEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Column(name = "journey_id")
    private UUID journeyId;

    @Column(name = "station_id")
    private UUID stationId;

    @Column(name = "connector_id")
    private UUID connectorId;

    @Column(name = "ad_hoc_location_name", length = 160)
    private String adHocLocationName;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_status", nullable = false, length = 24)
    private ChargingSessionStatus sessionStatus = ChargingSessionStatus.PLANNED;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 24)
    private ChargingDataSource dataSource;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "start_soc_pct", precision = 5, scale = 2)
    private BigDecimal startSocPct;

    @Column(name = "end_soc_pct", precision = 5, scale = 2)
    private BigDecimal endSocPct;

    @Column(name = "energy_delivered_kwh", precision = 8, scale = 3)
    private BigDecimal energyDeliveredKwh;

    @Column(name = "peak_power_kw", precision = 7, scale = 2)
    private BigDecimal peakPowerKw;

    @Column(name = "total_cost_inr", precision = 10, scale = 2)
    private BigDecimal totalCostInr;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected ChargingSession() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public ChargingSession(UUID id) {
        super(id);
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getVehicleId() {
        return vehicleId;
    }

    public void setVehicleId(UUID vehicleId) {
        this.vehicleId = vehicleId;
    }

    public UUID getJourneyId() {
        return journeyId;
    }

    public void setJourneyId(UUID journeyId) {
        this.journeyId = journeyId;
    }

    public UUID getStationId() {
        return stationId;
    }

    public void setStationId(UUID stationId) {
        this.stationId = stationId;
    }

    public UUID getConnectorId() {
        return connectorId;
    }

    public void setConnectorId(UUID connectorId) {
        this.connectorId = connectorId;
    }

    public String getAdHocLocationName() {
        return adHocLocationName;
    }

    public void setAdHocLocationName(String adHocLocationName) {
        this.adHocLocationName = adHocLocationName;
    }

    public ChargingSessionStatus getSessionStatus() {
        return sessionStatus;
    }

    public void setSessionStatus(ChargingSessionStatus sessionStatus) {
        this.sessionStatus = sessionStatus;
    }

    public ChargingDataSource getDataSource() {
        return dataSource;
    }

    public void setDataSource(ChargingDataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Instant endedAt) {
        this.endedAt = endedAt;
    }

    public BigDecimal getStartSocPct() {
        return startSocPct;
    }

    public void setStartSocPct(BigDecimal startSocPct) {
        this.startSocPct = startSocPct;
    }

    public BigDecimal getEndSocPct() {
        return endSocPct;
    }

    public void setEndSocPct(BigDecimal endSocPct) {
        this.endSocPct = endSocPct;
    }

    public BigDecimal getEnergyDeliveredKwh() {
        return energyDeliveredKwh;
    }

    public void setEnergyDeliveredKwh(BigDecimal energyDeliveredKwh) {
        this.energyDeliveredKwh = energyDeliveredKwh;
    }

    public BigDecimal getPeakPowerKw() {
        return peakPowerKw;
    }

    public void setPeakPowerKw(BigDecimal peakPowerKw) {
        this.peakPowerKw = peakPowerKw;
    }

    public BigDecimal getTotalCostInr() {
        return totalCostInr;
    }

    public void setTotalCostInr(BigDecimal totalCostInr) {
        this.totalCostInr = totalCostInr;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    /** @return {@code true} when this row is a soft-delete tombstone */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    @Column(name = "create_payload_hash", updatable = false, length = 64)
    private String createPayloadHash;

    public String getCreatePayloadHash() {
        return createPayloadHash;
    }

    public void setCreatePayloadHash(String createPayloadHash) {
        this.createPayloadHash = createPayloadHash;
    }
}
