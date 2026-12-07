package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.evora.backend.entity.enums.BatteryChemistry;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.DriveLayout;
import com.evora.backend.entity.enums.VehicleCategory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Shared static EV battery and charging specification (catalog or custom).
 * <p>Maps {@code evora.vehicle_battery_specs} (Flyway-managed; see {@code db/migration}).
 * <p>{@code null} means "not published by the manufacturer": catalogue values are never derived or guessed
 * (see {@code docs/catalog/BATTERY_SPEC_CATALOG_PROPOSAL.md}). {@code nominalCapacityKwh} is the capacity as
 * stated by the manufacturer; {@code usableCapacityKwh} is set only where a usable figure is published.
 */
@Entity
@Table(name = "vehicle_battery_specs", schema = "evora")
public class VehicleBatterySpec extends BaseEntity {

    @Column(name = "make", nullable = false, length = 80)
    private String make;

    @Column(name = "model", nullable = false, length = 100)
    private String model;

    @Column(name = "variant", length = 100)
    private String variant;

    @Column(name = "model_year")
    private Short modelYear;

    @Column(name = "generation", length = 80)
    private String generation;

    @Enumerated(EnumType.STRING)
    @Column(name = "drive_layout", length = 10)
    private DriveLayout driveLayout;

    @Column(name = "launched_on")
    private LocalDate launchedOn;

    @Column(name = "variant_names", length = 300)
    private String variantNames;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_category", nullable = false, length = 20)
    private VehicleCategory vehicleCategory;

    @Column(name = "nominal_capacity_kwh", nullable = false, precision = 8, scale = 3)
    private BigDecimal nominalCapacityKwh;

    @Column(name = "usable_capacity_kwh", precision = 8, scale = 3)
    private BigDecimal usableCapacityKwh;

    @Column(name = "rated_range_km", precision = 10, scale = 3)
    private BigDecimal ratedRangeKm;

    @Column(name = "range_test_cycle", length = 80)
    private String rangeTestCycle;

    @Column(name = "baseline_efficiency_wh_per_km", precision = 8, scale = 3)
    private BigDecimal baselineEfficiencyWhPerKm;

    @Column(name = "max_ac_charge_kw", precision = 7, scale = 2)
    private BigDecimal maxAcChargeKw;

    @Column(name = "max_dc_charge_kw", precision = 7, scale = 2)
    private BigDecimal maxDcChargeKw;

    @Enumerated(EnumType.STRING)
    @Column(name = "primary_connector_type", length = 32)
    private ConnectorType primaryConnectorType;

    @Enumerated(EnumType.STRING)
    @Column(name = "secondary_connector_type", length = 32)
    private ConnectorType secondaryConnectorType;

    @Enumerated(EnumType.STRING)
    @Column(name = "battery_chemistry", length = 32)
    private BatteryChemistry batteryChemistry;

    @Column(name = "nominal_voltage_v", precision = 6, scale = 2)
    private BigDecimal nominalVoltageV;

    @Column(name = "is_verified_catalog", nullable = false)
    private boolean verifiedCatalog = false;

    protected VehicleBatterySpec() {
        // for JPA
    }

    /**
     * @param id client- or server-generated identifier (offline-sync friendly)
     */
    public VehicleBatterySpec(UUID id) {
        super(id);
    }

    public String getMake() {
        return make;
    }

    public void setMake(String make) {
        this.make = make;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getVariant() {
        return variant;
    }

    public void setVariant(String variant) {
        this.variant = variant;
    }

    public Short getModelYear() {
        return modelYear;
    }

    public void setModelYear(Short modelYear) {
        this.modelYear = modelYear;
    }

    public String getGeneration() {
        return generation;
    }

    public void setGeneration(String generation) {
        this.generation = generation;
    }

    public DriveLayout getDriveLayout() {
        return driveLayout;
    }

    public void setDriveLayout(DriveLayout driveLayout) {
        this.driveLayout = driveLayout;
    }

    public LocalDate getLaunchedOn() {
        return launchedOn;
    }

    public void setLaunchedOn(LocalDate launchedOn) {
        this.launchedOn = launchedOn;
    }

    public String getVariantNames() {
        return variantNames;
    }

    public void setVariantNames(String variantNames) {
        this.variantNames = variantNames;
    }

    public String getRangeTestCycle() {
        return rangeTestCycle;
    }

    public void setRangeTestCycle(String rangeTestCycle) {
        this.rangeTestCycle = rangeTestCycle;
    }

    public VehicleCategory getVehicleCategory() {
        return vehicleCategory;
    }

    public void setVehicleCategory(VehicleCategory vehicleCategory) {
        this.vehicleCategory = vehicleCategory;
    }

    public BigDecimal getNominalCapacityKwh() {
        return nominalCapacityKwh;
    }

    public void setNominalCapacityKwh(BigDecimal nominalCapacityKwh) {
        this.nominalCapacityKwh = nominalCapacityKwh;
    }

    public BigDecimal getUsableCapacityKwh() {
        return usableCapacityKwh;
    }

    public void setUsableCapacityKwh(BigDecimal usableCapacityKwh) {
        this.usableCapacityKwh = usableCapacityKwh;
    }

    public BigDecimal getRatedRangeKm() {
        return ratedRangeKm;
    }

    public void setRatedRangeKm(BigDecimal ratedRangeKm) {
        this.ratedRangeKm = ratedRangeKm;
    }

    public BigDecimal getBaselineEfficiencyWhPerKm() {
        return baselineEfficiencyWhPerKm;
    }

    public void setBaselineEfficiencyWhPerKm(BigDecimal baselineEfficiencyWhPerKm) {
        this.baselineEfficiencyWhPerKm = baselineEfficiencyWhPerKm;
    }

    public BigDecimal getMaxAcChargeKw() {
        return maxAcChargeKw;
    }

    public void setMaxAcChargeKw(BigDecimal maxAcChargeKw) {
        this.maxAcChargeKw = maxAcChargeKw;
    }

    public BigDecimal getMaxDcChargeKw() {
        return maxDcChargeKw;
    }

    public void setMaxDcChargeKw(BigDecimal maxDcChargeKw) {
        this.maxDcChargeKw = maxDcChargeKw;
    }

    public ConnectorType getPrimaryConnectorType() {
        return primaryConnectorType;
    }

    public void setPrimaryConnectorType(ConnectorType primaryConnectorType) {
        this.primaryConnectorType = primaryConnectorType;
    }

    public ConnectorType getSecondaryConnectorType() {
        return secondaryConnectorType;
    }

    public void setSecondaryConnectorType(ConnectorType secondaryConnectorType) {
        this.secondaryConnectorType = secondaryConnectorType;
    }

    public BatteryChemistry getBatteryChemistry() {
        return batteryChemistry;
    }

    public void setBatteryChemistry(BatteryChemistry batteryChemistry) {
        this.batteryChemistry = batteryChemistry;
    }

    public BigDecimal getNominalVoltageV() {
        return nominalVoltageV;
    }

    public void setNominalVoltageV(BigDecimal nominalVoltageV) {
        this.nominalVoltageV = nominalVoltageV;
    }

    public boolean isVerifiedCatalog() {
        return verifiedCatalog;
    }

    public void setVerifiedCatalog(boolean verifiedCatalog) {
        this.verifiedCatalog = verifiedCatalog;
    }
}
