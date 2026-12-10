package com.evora.backend.dto.station;

import java.math.BigDecimal;
import java.util.List;

/**
 * Stations within a radius of a point, nearest first.
 *
 * @param distanceBasis always {@code STRAIGHT_LINE}: distances are great-circle, not driving distances
 * @param truncated     {@code true} when more stations matched than {@code limit}
 */
public record NearbyStationsResponse(
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal radiusKm,
        String distanceBasis,
        List<NearbyStation> stations,
        boolean truncated) {

    /** @param distanceKm great-circle distance from the search point, 3 decimals */
    public record NearbyStation(BigDecimal distanceKm, StationResponse station) {
    }
}
