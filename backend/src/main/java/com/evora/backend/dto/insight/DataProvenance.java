package com.evora.backend.dto.insight;

import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.SocSource;
import java.util.Collection;

/**
 * Where a value comes from, so the app can label it honestly.
 * <ul>
 *   <li>{@code MEASURED}: reported by the vehicle (OBD or OEM telemetry)</li>
 *   <li>{@code USER_ENTERED}: typed in by the driver</li>
 *   <li>{@code ESTIMATED}: calculated by the app, not observed</li>
 *   <li>{@code CATALOGUE}: a published specification value, not data about this vehicle</li>
 * </ul>
 */
public enum DataProvenance {
    MEASURED,
    USER_ENTERED,
    ESTIMATED,
    CATALOGUE;

    public static DataProvenance of(SocSource source) {
        return switch (source) {
            case TELEMETRY_OBD, TELEMETRY_OEM -> MEASURED;
            case MANUAL -> USER_ENTERED;
            case ESTIMATED -> ESTIMATED;
        };
    }

    /** Charging data: metered by the vehicle or billed by the charge point operator counts as measured. */
    public static DataProvenance of(ChargingDataSource source) {
        return switch (source) {
            case TELEMETRY, CPO_RECEIPT -> MEASURED;
            case MANUAL -> USER_ENTERED;
            case ESTIMATED -> ESTIMATED;
        };
    }

    /** The weakest provenance among the contributing readings: one estimate makes the whole figure an estimate. */
    public static DataProvenance weakest(long estimatedCount, long userEnteredCount) {
        if (estimatedCount > 0) {
            return ESTIMATED;
        }
        return userEnteredCount > 0 ? USER_ENTERED : MEASURED;
    }

    public static DataProvenance weakest(Collection<SocSource> sources) {
        return weakest(sources.stream().filter(s -> s == SocSource.ESTIMATED).count(),
                sources.stream().filter(s -> s == SocSource.MANUAL).count());
    }
}
