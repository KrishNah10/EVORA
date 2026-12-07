package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.TelemetryCapability;
import com.evora.backend.entity.enums.VehicleStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A user-owned EV. Ownership is {@code userId}; live SoC lives in {@link BatteryConsumptionRecord}.
 * <p>Maps {@code evora.vehicles} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "vehicles", schema = "evora")
public class Vehicle extends SyncableEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "battery_spec_id", nullable = false)
    private UUID batterySpecId;

    @Column(name = "nickname", nullable = false, length = 80)
    private String nickname;

    @Column(name = "registration_number", length = 20)
    private String registrationNumber;

    @Column(name = "vin", length = 32)
    private String vin;

    @Enumerated(EnumType.STRING)
    @Column(name = "telemetry_capability", nullable = false, length = 24)
    private TelemetryCapability telemetryCapability = TelemetryCapability.NONE;

    @Column(name = "telemetry_provider", length = 60)
    private String telemetryProvider;

    @Column(name = "min_reserve_soc_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal minReserveSocPct = new BigDecimal("15.00");

    @Column(name = "target_charge_soc_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal targetChargeSocPct = new BigDecimal("80.00");

    @Column(name = "is_default", nullable = false)
    private boolean defaultVehicle = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_status", nullable = false, length = 20)
    private VehicleStatus vehicleStatus = VehicleStatus.ACTIVE;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Vehicle() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public Vehicle(UUID id) {
        super(id);
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getBatterySpecId() {
        return batterySpecId;
    }

    public void setBatterySpecId(UUID batterySpecId) {
        this.batterySpecId = batterySpecId;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public void setRegistrationNumber(String registrationNumber) {
        this.registrationNumber = registrationNumber;
    }

    public String getVin() {
        return vin;
    }

    public void setVin(String vin) {
        this.vin = vin;
    }

    public TelemetryCapability getTelemetryCapability() {
        return telemetryCapability;
    }

    public void setTelemetryCapability(TelemetryCapability telemetryCapability) {
        this.telemetryCapability = telemetryCapability;
    }

    public String getTelemetryProvider() {
        return telemetryProvider;
    }

    public void setTelemetryProvider(String telemetryProvider) {
        this.telemetryProvider = telemetryProvider;
    }

    public BigDecimal getMinReserveSocPct() {
        return minReserveSocPct;
    }

    public void setMinReserveSocPct(BigDecimal minReserveSocPct) {
        this.minReserveSocPct = minReserveSocPct;
    }

    public BigDecimal getTargetChargeSocPct() {
        return targetChargeSocPct;
    }

    public void setTargetChargeSocPct(BigDecimal targetChargeSocPct) {
        this.targetChargeSocPct = targetChargeSocPct;
    }

    public boolean isDefaultVehicle() {
        return defaultVehicle;
    }

    public void setDefaultVehicle(boolean defaultVehicle) {
        this.defaultVehicle = defaultVehicle;
    }

    public VehicleStatus getVehicleStatus() {
        return vehicleStatus;
    }

    public void setVehicleStatus(VehicleStatus vehicleStatus) {
        this.vehicleStatus = vehicleStatus;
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
