package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.JourneyStatus;
import com.evora.backend.entity.enums.SocSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * User-planned or offline-initiated trip tied to one owned vehicle ({@code (userId, vehicleId)} composite FK).
 * <p>Maps {@code evora.journeys} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "journeys", schema = "evora")
public class Journey extends SyncableEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Column(name = "title", length = 160)
    private String title;

    @Column(name = "origin_name", nullable = false, length = 180)
    private String originName;

    @Column(name = "origin_latitude", nullable = false, precision = 9, scale = 6)
    private BigDecimal originLatitude;

    @Column(name = "origin_longitude", nullable = false, precision = 9, scale = 6)
    private BigDecimal originLongitude;

    @Column(name = "destination_name", nullable = false, length = 180)
    private String destinationName;

    @Column(name = "destination_latitude", nullable = false, precision = 9, scale = 6)
    private BigDecimal destinationLatitude;

    @Column(name = "destination_longitude", nullable = false, precision = 9, scale = 6)
    private BigDecimal destinationLongitude;

    @Column(name = "initial_soc_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal initialSocPct;

    @Enumerated(EnumType.STRING)
    @Column(name = "initial_soc_source", nullable = false, length = 24)
    private SocSource initialSocSource;

    @Column(name = "target_arrival_soc_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal targetArrivalSocPct;

    @Column(name = "planned_departure_at")
    private Instant plannedDepartureAt;

    @Column(name = "actual_started_at")
    private Instant actualStartedAt;

    @Column(name = "actual_completed_at")
    private Instant actualCompletedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "journey_status", nullable = false, length = 24)
    private JourneyStatus journeyStatus = JourneyStatus.PLANNED;

    @Column(name = "offline_created", nullable = false)
    private boolean offlineCreated = false;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Journey() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public Journey(UUID id) {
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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getOriginName() {
        return originName;
    }

    public void setOriginName(String originName) {
        this.originName = originName;
    }

    public BigDecimal getOriginLatitude() {
        return originLatitude;
    }

    public void setOriginLatitude(BigDecimal originLatitude) {
        this.originLatitude = originLatitude;
    }

    public BigDecimal getOriginLongitude() {
        return originLongitude;
    }

    public void setOriginLongitude(BigDecimal originLongitude) {
        this.originLongitude = originLongitude;
    }

    public String getDestinationName() {
        return destinationName;
    }

    public void setDestinationName(String destinationName) {
        this.destinationName = destinationName;
    }

    public BigDecimal getDestinationLatitude() {
        return destinationLatitude;
    }

    public void setDestinationLatitude(BigDecimal destinationLatitude) {
        this.destinationLatitude = destinationLatitude;
    }

    public BigDecimal getDestinationLongitude() {
        return destinationLongitude;
    }

    public void setDestinationLongitude(BigDecimal destinationLongitude) {
        this.destinationLongitude = destinationLongitude;
    }

    public BigDecimal getInitialSocPct() {
        return initialSocPct;
    }

    public void setInitialSocPct(BigDecimal initialSocPct) {
        this.initialSocPct = initialSocPct;
    }

    public SocSource getInitialSocSource() {
        return initialSocSource;
    }

    public void setInitialSocSource(SocSource initialSocSource) {
        this.initialSocSource = initialSocSource;
    }

    public BigDecimal getTargetArrivalSocPct() {
        return targetArrivalSocPct;
    }

    public void setTargetArrivalSocPct(BigDecimal targetArrivalSocPct) {
        this.targetArrivalSocPct = targetArrivalSocPct;
    }

    public Instant getPlannedDepartureAt() {
        return plannedDepartureAt;
    }

    public void setPlannedDepartureAt(Instant plannedDepartureAt) {
        this.plannedDepartureAt = plannedDepartureAt;
    }

    public Instant getActualStartedAt() {
        return actualStartedAt;
    }

    public void setActualStartedAt(Instant actualStartedAt) {
        this.actualStartedAt = actualStartedAt;
    }

    public Instant getActualCompletedAt() {
        return actualCompletedAt;
    }

    public void setActualCompletedAt(Instant actualCompletedAt) {
        this.actualCompletedAt = actualCompletedAt;
    }

    public JourneyStatus getJourneyStatus() {
        return journeyStatus;
    }

    public void setJourneyStatus(JourneyStatus journeyStatus) {
        this.journeyStatus = journeyStatus;
    }

    public boolean isOfflineCreated() {
        return offlineCreated;
    }

    public void setOfflineCreated(boolean offlineCreated) {
        this.offlineCreated = offlineCreated;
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
