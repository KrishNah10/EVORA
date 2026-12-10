package com.evora.backend.dto.insight;

import java.math.BigDecimal;

/**
 * Observed driving efficiency over a period, with how it was calculated.
 *
 * @param whPerKm               {@code sum(energyConsumedKwh) x 1000 / sum(distanceDeltaKm)} over the readings that carry
 *                              both values; {@code null} when {@link #unavailableReason} is set
 * @param provenance            the weakest provenance of the contributing readings; {@code null} when unavailable
 * @param contributingReadings  readings that carry both an energy and a distance value
 * @param distanceKm            summed distance of those readings
 * @param energyKwh             summed energy of those readings
 * @param vsCataloguePct        {@code (whPerKm - catalogue) / catalogue x 100}; positive means more energy per km than
 *                              the published figure; {@code null} when either side is missing
 * @param basis                 the formula, for display and audit
 * @param unavailableReason     {@code NO_ENERGY_AND_DISTANCE_READINGS} or {@code DISTANCE_BELOW_MINIMUM}; {@code null}
 *                              when a value is available
 */
public record EnergyEfficiency(
        BigDecimal whPerKm,
        DataProvenance provenance,
        long contributingReadings,
        BigDecimal distanceKm,
        BigDecimal energyKwh,
        BigDecimal vsCataloguePct,
        String basis,
        String unavailableReason) {

    public static final String BASIS =
            "sum(energyConsumedKwh) x 1000 / sum(distanceDeltaKm) over readings that carry both values";
}
