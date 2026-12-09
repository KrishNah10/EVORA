package com.evora.backend.dto.journey;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Inputs for a journey energy estimate. Nothing is stored.
 *
 * @param roadDistanceKm      the road distance when the caller knows it (from a route the user entered or a free
 *                            on-device planner); when omitted, the straight-line distance times a detour factor is
 *                            used and labelled as such
 * @param targetArrivalSocPct the state of charge to arrive with; the vehicle's reserve when omitted
 */
public record JourneyEstimateRequest(
        @NotNull UUID vehicleId,
        @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal originLatitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal originLongitude,
        @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal destinationLatitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal destinationLongitude,
        @NotNull @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal initialSocPct,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal targetArrivalSocPct,
        @DecimalMin("0.000") @DecimalMax("20000.000") @Digits(integer = 5, fraction = 3) BigDecimal roadDistanceKm) {
}
