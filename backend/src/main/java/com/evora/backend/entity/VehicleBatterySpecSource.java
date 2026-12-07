package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A manufacturer document that supports values of one catalogue specification.
 * <p>Maps {@code evora.vehicle_battery_spec_sources} (Flyway V6). Rows are curated through migrations only;
 * the API exposes them read-only.
 */
@Entity
@Table(name = "vehicle_battery_spec_sources", schema = "evora")
public class VehicleBatterySpecSource extends BaseEntity {

    @Column(name = "battery_spec_id", nullable = false, updatable = false)
    private UUID batterySpecId;

    @Column(name = "source_url", nullable = false, length = 1000)
    private String sourceUrl;

    @Column(name = "source_title", nullable = false, length = 300)
    private String sourceTitle;

    @Column(name = "publisher", nullable = false, length = 120)
    private String publisher;

    @Column(name = "published_on")
    private LocalDate publishedOn;

    @Column(name = "verified_on", nullable = false)
    private LocalDate verifiedOn;

    /** Comma-separated column names this source supports, e.g. {@code nominal_capacity_kwh,rated_range_km}. */
    @Column(name = "fields_covered", nullable = false, length = 300)
    private String fieldsCovered;

    /** Verbatim wording, superseded figures and documented conflicts. */
    @Column(name = "evidence_note", columnDefinition = "text")
    private String evidenceNote;

    protected VehicleBatterySpecSource() {
        // for JPA
    }

    public VehicleBatterySpecSource(UUID id) {
        super(id);
    }

    public UUID getBatterySpecId() {
        return batterySpecId;
    }

    public void setBatterySpecId(UUID batterySpecId) {
        this.batterySpecId = batterySpecId;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public void setSourceUrl(String sourceUrl) {
        this.sourceUrl = sourceUrl;
    }

    public String getSourceTitle() {
        return sourceTitle;
    }

    public void setSourceTitle(String sourceTitle) {
        this.sourceTitle = sourceTitle;
    }

    public String getPublisher() {
        return publisher;
    }

    public void setPublisher(String publisher) {
        this.publisher = publisher;
    }

    public LocalDate getPublishedOn() {
        return publishedOn;
    }

    public void setPublishedOn(LocalDate publishedOn) {
        this.publishedOn = publishedOn;
    }

    public LocalDate getVerifiedOn() {
        return verifiedOn;
    }

    public void setVerifiedOn(LocalDate verifiedOn) {
        this.verifiedOn = verifiedOn;
    }

    public String getFieldsCovered() {
        return fieldsCovered;
    }

    public void setFieldsCovered(String fieldsCovered) {
        this.fieldsCovered = fieldsCovered;
    }

    public String getEvidenceNote() {
        return evidenceNote;
    }

    public void setEvidenceNote(String evidenceNote) {
        this.evidenceNote = evidenceNote;
    }
}
