package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.ConfidenceLevel;
import com.evora.backend.entity.enums.RouteSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

/**
 * Candidate, selected or offline-recalculated route snapshot of a {@link Journey}.
 * <p>Maps {@code evora.journey_routes} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "journey_routes", schema = "evora")
public class JourneyRoute extends SyncableEntity {

    @Column(name = "journey_id", nullable = false, updatable = false)
    private UUID journeyId;

    @Column(name = "route_version", nullable = false)
    private int routeVersion = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "route_source", nullable = false, length = 24)
    private RouteSource routeSource;

    @Column(name = "total_distance_km", nullable = false, precision = 10, scale = 3)
    private BigDecimal totalDistanceKm;

    @Column(name = "estimated_duration_minutes", nullable = false)
    private int estimatedDurationMinutes;

    @Column(name = "estimated_energy_kwh", nullable = false, precision = 8, scale = 3)
    private BigDecimal estimatedEnergyKwh;

    @Column(name = "estimated_arrival_soc_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal estimatedArrivalSocPct;

    @Column(name = "predicted_charging_stops", nullable = false)
    private int predictedChargingStops = 0;

    @Column(name = "encoded_polyline", columnDefinition = "text")
    private String encodedPolyline;

    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "waypoints_summary_json", columnDefinition = "jsonb")
    private String waypointsSummaryJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "confidence_level", nullable = false, length = 16)
    private ConfidenceLevel confidenceLevel = ConfidenceLevel.MEDIUM;

    @Column(name = "is_selected", nullable = false)
    private boolean selected = false;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected JourneyRoute() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public JourneyRoute(UUID id) {
        super(id);
    }

    public UUID getJourneyId() {
        return journeyId;
    }

    public void setJourneyId(UUID journeyId) {
        this.journeyId = journeyId;
    }

    public int getRouteVersion() {
        return routeVersion;
    }

    public void setRouteVersion(int routeVersion) {
        this.routeVersion = routeVersion;
    }

    public RouteSource getRouteSource() {
        return routeSource;
    }

    public void setRouteSource(RouteSource routeSource) {
        this.routeSource = routeSource;
    }

    public BigDecimal getTotalDistanceKm() {
        return totalDistanceKm;
    }

    public void setTotalDistanceKm(BigDecimal totalDistanceKm) {
        this.totalDistanceKm = totalDistanceKm;
    }

    public int getEstimatedDurationMinutes() {
        return estimatedDurationMinutes;
    }

    public void setEstimatedDurationMinutes(int estimatedDurationMinutes) {
        this.estimatedDurationMinutes = estimatedDurationMinutes;
    }

    public BigDecimal getEstimatedEnergyKwh() {
        return estimatedEnergyKwh;
    }

    public void setEstimatedEnergyKwh(BigDecimal estimatedEnergyKwh) {
        this.estimatedEnergyKwh = estimatedEnergyKwh;
    }

    public BigDecimal getEstimatedArrivalSocPct() {
        return estimatedArrivalSocPct;
    }

    public void setEstimatedArrivalSocPct(BigDecimal estimatedArrivalSocPct) {
        this.estimatedArrivalSocPct = estimatedArrivalSocPct;
    }

    public int getPredictedChargingStops() {
        return predictedChargingStops;
    }

    public void setPredictedChargingStops(int predictedChargingStops) {
        this.predictedChargingStops = predictedChargingStops;
    }

    public String getEncodedPolyline() {
        return encodedPolyline;
    }

    public void setEncodedPolyline(String encodedPolyline) {
        this.encodedPolyline = encodedPolyline;
    }

    public String getWaypointsSummaryJson() {
        return waypointsSummaryJson;
    }

    public void setWaypointsSummaryJson(String waypointsSummaryJson) {
        this.waypointsSummaryJson = waypointsSummaryJson;
    }

    public ConfidenceLevel getConfidenceLevel() {
        return confidenceLevel;
    }

    public void setConfidenceLevel(ConfidenceLevel confidenceLevel) {
        this.confidenceLevel = confidenceLevel;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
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
