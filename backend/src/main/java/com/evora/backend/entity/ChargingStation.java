package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.StationAccessType;
import com.evora.backend.entity.enums.StationExternalSource;
import com.evora.backend.entity.enums.StationOperationalStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Shared charging station catalog entry, cached for offline-first routing.
 * <p>Maps {@code evora.charging_stations} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "charging_stations", schema = "evora")
public class ChargingStation extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "external_source", length = 40)
    private StationExternalSource externalSource;

    @Column(name = "external_station_id", length = 120)
    private String externalStationId;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "operator_name", length = 120)
    private String operatorName;

    @Column(name = "latitude", nullable = false, precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", nullable = false, precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "address_line", length = 255)
    private String addressLine;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode = "IN";

    @Enumerated(EnumType.STRING)
    @Column(name = "access_type", nullable = false, length = 24)
    private StationAccessType accessType = StationAccessType.PUBLIC;

    @Enumerated(EnumType.STRING)
    @Column(name = "operational_status", nullable = false, length = 24)
    private StationOperationalStatus operationalStatus = StationOperationalStatus.UNKNOWN;

    @Column(name = "is_24x7")
    private Boolean open24x7;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability_source", nullable = false, length = 24)
    private AvailabilitySource availabilitySource = AvailabilitySource.ESTIMATED;

    @Column(name = "last_status_synced_at")
    private Instant lastStatusSyncedAt;

    protected ChargingStation() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public ChargingStation(UUID id) {
        super(id);
    }

    public StationExternalSource getExternalSource() {
        return externalSource;
    }

    public void setExternalSource(StationExternalSource externalSource) {
        this.externalSource = externalSource;
    }

    public String getExternalStationId() {
        return externalStationId;
    }

    public void setExternalStationId(String externalStationId) {
        this.externalStationId = externalStationId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getOperatorName() {
        return operatorName;
    }

    public void setOperatorName(String operatorName) {
        this.operatorName = operatorName;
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

    public String getAddressLine() {
        return addressLine;
    }

    public void setAddressLine(String addressLine) {
        this.addressLine = addressLine;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public StationAccessType getAccessType() {
        return accessType;
    }

    public void setAccessType(StationAccessType accessType) {
        this.accessType = accessType;
    }

    public StationOperationalStatus getOperationalStatus() {
        return operationalStatus;
    }

    public void setOperationalStatus(StationOperationalStatus operationalStatus) {
        this.operationalStatus = operationalStatus;
    }

    public Boolean getOpen24x7() {
        return open24x7;
    }

    public void setOpen24x7(Boolean open24x7) {
        this.open24x7 = open24x7;
    }

    public AvailabilitySource getAvailabilitySource() {
        return availabilitySource;
    }

    public void setAvailabilitySource(AvailabilitySource availabilitySource) {
        this.availabilitySource = availabilitySource;
    }

    public Instant getLastStatusSyncedAt() {
        return lastStatusSyncedAt;
    }

    public void setLastStatusSyncedAt(Instant lastStatusSyncedAt) {
        this.lastStatusSyncedAt = lastStatusSyncedAt;
    }
}
