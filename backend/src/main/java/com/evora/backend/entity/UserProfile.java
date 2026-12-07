package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.DistanceUnit;

import java.util.UUID;

/**
 * EVORA profile of a signed-in user. {@code id} equals the identity provider subject (JWT {@code sub}).
 * <p>Maps {@code evora.user_profiles} (Flyway-managed; see {@code db/migration}).
 */
@Entity
@Table(name = "user_profiles", schema = "evora")
public class UserProfile extends SyncableEntity {

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_distance_unit", nullable = false, length = 10)
    private DistanceUnit preferredDistanceUnit = DistanceUnit.KM;

    @Column(name = "preferred_currency", nullable = false, length = 3)
    private String preferredCurrency = "INR";

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = "Asia/Kolkata";

    protected UserProfile() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public UserProfile(UUID id) {
        super(id);
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public DistanceUnit getPreferredDistanceUnit() {
        return preferredDistanceUnit;
    }

    public void setPreferredDistanceUnit(DistanceUnit preferredDistanceUnit) {
        this.preferredDistanceUnit = preferredDistanceUnit;
    }

    public String getPreferredCurrency() {
        return preferredCurrency;
    }

    public void setPreferredCurrency(String preferredCurrency) {
        this.preferredCurrency = preferredCurrency;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }
}
