package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.SocSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Time-ordered SoC / consumption observation or estimate for an owned vehicle.
 * <p>Maps {@code evora.battery_consumption_records} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "battery_consumption_records", schema = "evora")
public class BatteryConsumptionRecord extends SyncableEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Column(name = "journey_id")
    private UUID journeyId;

    @Column(name = "journey_route_id")
    private UUID journeyRouteId;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 24)
    private SocSource dataSource;

    @Column(name = "soc_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal socPct;

    @Column(name = "soh_pct", precision = 5, scale = 2)
    private BigDecimal sohPct;

    @Column(name = "estimated_remaining_range_km", precision = 10, scale = 3)
    private BigDecimal estimatedRemainingRangeKm;

    @Column(name = "odometer_km", precision = 10, scale = 3)
    private BigDecimal odometerKm;

    @Column(name = "distance_delta_km", precision = 10, scale = 3)
    private BigDecimal distanceDeltaKm;

    @Column(name = "energy_consumed_kwh", precision = 8, scale = 3)
    private BigDecimal energyConsumedKwh;

    @Column(name = "avg_consumption_wh_per_km", precision = 8, scale = 3)
    private BigDecimal avgConsumptionWhPerKm;

    @Column(name = "battery_temp_celsius", precision = 5, scale = 2)
    private BigDecimal batteryTempCelsius;

    @Column(name = "ambient_temp_celsius", precision = 5, scale = 2)
    private BigDecimal ambientTempCelsius;

    @Column(name = "latitude", precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private BigDecimal longitude;

    protected BatteryConsumptionRecord() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public BatteryConsumptionRecord(UUID id) {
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

    public UUID getJourneyRouteId() {
        return journeyRouteId;
    }

    public void setJourneyRouteId(UUID journeyRouteId) {
        this.journeyRouteId = journeyRouteId;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(Instant recordedAt) {
        this.recordedAt = recordedAt;
    }

    public SocSource getDataSource() {
        return dataSource;
    }

    public void setDataSource(SocSource dataSource) {
        this.dataSource = dataSource;
    }

    public BigDecimal getSocPct() {
        return socPct;
    }

    public void setSocPct(BigDecimal socPct) {
        this.socPct = socPct;
    }

    public BigDecimal getSohPct() {
        return sohPct;
    }

    public void setSohPct(BigDecimal sohPct) {
        this.sohPct = sohPct;
    }

    public BigDecimal getEstimatedRemainingRangeKm() {
        return estimatedRemainingRangeKm;
    }

    public void setEstimatedRemainingRangeKm(BigDecimal estimatedRemainingRangeKm) {
        this.estimatedRemainingRangeKm = estimatedRemainingRangeKm;
    }

    public BigDecimal getOdometerKm() {
        return odometerKm;
    }

    public void setOdometerKm(BigDecimal odometerKm) {
        this.odometerKm = odometerKm;
    }

    public BigDecimal getDistanceDeltaKm() {
        return distanceDeltaKm;
    }

    public void setDistanceDeltaKm(BigDecimal distanceDeltaKm) {
        this.distanceDeltaKm = distanceDeltaKm;
    }

    public BigDecimal getEnergyConsumedKwh() {
        return energyConsumedKwh;
    }

    public void setEnergyConsumedKwh(BigDecimal energyConsumedKwh) {
        this.energyConsumedKwh = energyConsumedKwh;
    }

    public BigDecimal getAvgConsumptionWhPerKm() {
        return avgConsumptionWhPerKm;
    }

    public void setAvgConsumptionWhPerKm(BigDecimal avgConsumptionWhPerKm) {
        this.avgConsumptionWhPerKm = avgConsumptionWhPerKm;
    }

    public BigDecimal getBatteryTempCelsius() {
        return batteryTempCelsius;
    }

    public void setBatteryTempCelsius(BigDecimal batteryTempCelsius) {
        this.batteryTempCelsius = batteryTempCelsius;
    }

    public BigDecimal getAmbientTempCelsius() {
        return ambientTempCelsius;
    }

    public void setAmbientTempCelsius(BigDecimal ambientTempCelsius) {
        this.ambientTempCelsius = ambientTempCelsius;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public void setLatitude(BigDecimal latitude) {
        this.latitude = latitude;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public void setLongitude(BigDecimal longitude) {
        this.longitude = longitude;
    }
}
