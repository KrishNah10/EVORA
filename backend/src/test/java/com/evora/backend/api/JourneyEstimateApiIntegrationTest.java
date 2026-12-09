package com.evora.backend.api;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/**
 * {@code POST /api/v1/journey-estimates}: deterministic trip energy estimates that state their basis and limits,
 * use the vehicle's own measured efficiency only when there is enough of it, and never call an external service.
 */
class JourneyEstimateApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String ESTIMATES = "/api/v1/journey-estimates";
    /** Chennai to Puducherry: 136.452 km great-circle. */
    private static final String TRIP = """
            "originLatitude": 13.0827, "originLongitude": 80.2707,
            "destinationLatitude": 11.9416, "destinationLongitude": 79.8083""";

    @Autowired
    private VehicleBatterySpecRepository specs;

    private String ownerToken;
    private String vehicleId;

    @BeforeEach
    void setUp() throws Exception {
        UUID specId = specs.save(TestFixtures.spec()).getId(); // 45 nominal, 40.5 usable kWh, 140 Wh/km
        ownerToken = bearer(newUser());
        vehicleId = createVehicle(ownerToken, specId); // reserve 15 %, charge target 80 % (defaults)
    }

    @Test
    void withoutARoadDistanceTheStraightLineAndCatalogueAreUsedAndLabelled() throws Exception {
        estimate(ownerToken, body("88", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provenance").value("ESTIMATED"))
                .andExpect(jsonPath("$.confidenceLevel").value("LOW"))
                .andExpect(jsonPath("$.distance.straightLineKm").value(136.452))
                .andExpect(jsonPath("$.distance.detourFactor").value(1.30))
                .andExpect(jsonPath("$.distance.km").value(177.388))
                .andExpect(jsonPath("$.distance.basis").value("STRAIGHT_LINE_WITH_DETOUR_FACTOR"))
                .andExpect(jsonPath("$.efficiency.source").value("CATALOGUE"))
                .andExpect(jsonPath("$.efficiency.provenance").value("CATALOGUE"))
                .andExpect(jsonPath("$.efficiency.whPerKm").value(140))
                .andExpect(jsonPath("$.capacity.kwh").value(40.5))
                .andExpect(jsonPath("$.capacity.basis").value("USABLE"))
                .andExpect(jsonPath("$.energyKwh").value(24.834))
                .andExpect(jsonPath("$.arrivalSocPct").value(26.68))
                .andExpect(jsonPath("$.targetArrivalSocPct").value(15))
                .andExpect(jsonPath("$.chargingNeeded").value(false))
                .andExpect(jsonPath("$.minimumChargingStops").value(0))
                .andExpect(jsonPath("$.drivingMinutes").value(213))
                .andExpect(jsonPath("$.assumedAverageSpeedKmh").value(50))
                .andExpect(jsonPath("$.limitations", hasItems("NO_ROUTE_GEOMETRY", "NO_LIVE_TRAFFIC",
                        "NO_ELEVATION", "NO_WEATHER", "NO_CHARGER_AVAILABILITY", "DRIVING_TIME_EXCLUDES_CHARGING")))
                .andExpect(jsonPath("$.unavailableReason").value(nullValue()));
    }

    @Test
    void aKnownRoadDistanceRaisesConfidenceAndDropsTheDetourFactor() throws Exception {
        // 151.2 km x 140 Wh/km = 21.168 kWh = 52.27 % of 40.5 kWh.
        estimate(ownerToken, body("88", ", \"roadDistanceKm\": 151.2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confidenceLevel").value("MEDIUM"))
                .andExpect(jsonPath("$.distance.basis").value("ROAD_DISTANCE_PROVIDED"))
                .andExpect(jsonPath("$.distance.km").value(151.2))
                .andExpect(jsonPath("$.distance.detourFactor").value(nullValue()))
                .andExpect(jsonPath("$.energyKwh").value(21.168))
                .andExpect(jsonPath("$.arrivalSocPct").value(35.73))
                .andExpect(jsonPath("$.limitations", not(hasItem("NO_ROUTE_GEOMETRY"))));
    }

    @Test
    void chargingStopsAreALowerBoundFromTheReserveToTheChargeTarget() throws Exception {
        // From 40 %: 10.125 kWh usable above the 15 % target; 11.043 kWh still needed; 26.325 kWh per stop -> 1.
        estimate(ownerToken, body("40", ", \"roadDistanceKm\": 151.2"))
                .andExpect(jsonPath("$.arrivalSocPct").value(-12.27))
                .andExpect(jsonPath("$.chargingNeeded").value(true))
                .andExpect(jsonPath("$.minimumChargingStops").value(1));
        // 1000 km from full: 140 kWh; 34.425 available; 105.575 / 26.325 = 4.01 -> 5 stops.
        estimate(ownerToken, body("100", ", \"roadDistanceKm\": 1000"))
                .andExpect(jsonPath("$.energyKwh").value(140))
                .andExpect(jsonPath("$.minimumChargingStops").value(5));
        // A higher arrival target than the reserve is honoured.
        estimate(ownerToken, body("88", ", \"roadDistanceKm\": 151.2, \"targetArrivalSocPct\": 40"))
                .andExpect(jsonPath("$.targetArrivalSocPct").value(40))
                .andExpect(jsonPath("$.chargingNeeded").value(true))
                .andExpect(jsonPath("$.minimumChargingStops").value(1));
    }

    @Test
    void enoughMeasuredDrivingReplacesTheCatalogueFigure() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        // 40 km measured is below the 50 km threshold: the catalogue is still used.
        upload(reading(now.minus(3, ChronoUnit.HOURS), "TELEMETRY_OBD", "40", "6"));
        estimate(ownerToken, body("88", ", \"roadDistanceKm\": 150"))
                .andExpect(jsonPath("$.efficiency.source").value("CATALOGUE"));

        // 60 km and 9 kWh measured: 150 Wh/km, the vehicle's own figure.
        upload(reading(now.minus(2, ChronoUnit.HOURS), "TELEMETRY_OEM", "20", "3"));
        estimate(ownerToken, body("88", ", \"roadDistanceKm\": 150"))
                .andExpect(jsonPath("$.efficiency.source").value("OBSERVED"))
                .andExpect(jsonPath("$.efficiency.provenance").value("MEASURED"))
                .andExpect(jsonPath("$.efficiency.whPerKm").value(150.0))
                .andExpect(jsonPath("$.efficiency.observedDistanceKm").value(60))
                .andExpect(jsonPath("$.energyKwh").value(22.5))
                .andExpect(jsonPath("$.confidenceLevel").value("HIGH"))
                .andExpect(jsonPath("$.provenance").value("ESTIMATED"));

        // One user-entered reading in the mix: no longer purely measured, so the catalogue is used again.
        upload(reading(now.minus(1, ChronoUnit.HOURS), "MANUAL", "10", "1"));
        estimate(ownerToken, body("88", ", \"roadDistanceKm\": 150"))
                .andExpect(jsonPath("$.efficiency.source").value("CATALOGUE"))
                .andExpect(jsonPath("$.confidenceLevel").value("MEDIUM"));
    }

    @Test
    void withoutAnyEfficiencyFigureNoEnergyIsInvented() throws Exception {
        VehicleBatterySpec bare = TestFixtures.spec();
        bare.setBaselineEfficiencyWhPerKm(null);
        bare.setUsableCapacityKwh(null);
        String bareVehicle = createVehicle(ownerToken, specs.save(bare).getId());
        estimate(ownerToken, ("{\"vehicleId\": \"%s\", %s, \"initialSocPct\": 80}").formatted(bareVehicle, TRIP))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unavailableReason").value("NO_EFFICIENCY_DATA"))
                .andExpect(jsonPath("$.efficiency").value(nullValue()))
                .andExpect(jsonPath("$.energyKwh").value(nullValue()))
                .andExpect(jsonPath("$.arrivalSocPct").value(nullValue()))
                .andExpect(jsonPath("$.chargingNeeded").value(nullValue()))
                .andExpect(jsonPath("$.capacity.basis").value("NOMINAL"))
                .andExpect(jsonPath("$.capacity.kwh").value(45))
                .andExpect(jsonPath("$.confidenceLevel").value("LOW"));
    }

    @Test
    void invalidInputsAreRejected() throws Exception {
        expectFieldError(body("88", ", \"roadDistanceKm\": 100"), "roadDistanceKm"); // shorter than 136 km
        expectFieldError(body("101", ""), "initialSocPct");
        expectFieldError(body("88", ", \"targetArrivalSocPct\": -1"), "targetArrivalSocPct");
        expectFieldError(("{%s, \"initialSocPct\": 80}").formatted(TRIP), "vehicleId");
        expectFieldError(("{\"vehicleId\": \"%s\", \"originLatitude\": 91, \"originLongitude\": 0,"
                + " \"destinationLatitude\": 0, \"destinationLongitude\": 0, \"initialSocPct\": 80}")
                .formatted(vehicleId), "originLatitude");
    }

    @Test
    void estimatesAreOwnerScoped() throws Exception {
        String otherToken = bearer(newUser());
        estimate(otherToken, body("88", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("vehicleId"));
        expectFieldError(body("88", "").replace(vehicleId, UUID.randomUUID().toString()), "vehicleId");
        mvc.perform(post(ESTIMATES).contentType(MediaType.APPLICATION_JSON).content(body("88", "")))
                .andExpect(status().isUnauthorized());
    }

    private String body(String initialSoc, String extra) {
        return "{\"vehicleId\": \"%s\", %s, \"initialSocPct\": %s%s}".formatted(vehicleId, TRIP, initialSoc, extra);
    }

    private void expectFieldError(String body, String field) throws Exception {
        estimate(ownerToken, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private ResultActions estimate(String token, String body) throws Exception {
        return mvc.perform(postJson(ESTIMATES, token, body));
    }

    private String reading(Instant at, String source, String distanceKm, String energyKwh) {
        return ("{\"vehicleId\": \"%s\", \"recordedAt\": \"%s\", \"socPct\": 70, \"dataSource\": \"%s\","
                + " \"distanceDeltaKm\": %s, \"energyConsumedKwh\": %s}")
                .formatted(vehicleId, at, source, distanceKm, energyKwh);
    }

    private void upload(String reading) throws Exception {
        mvc.perform(postJson("/api/v1/battery-records", ownerToken, "{\"records\": [" + reading + "]}"))
                .andExpect(status().isCreated());
    }

    private String createVehicle(String token, UUID specId) throws Exception {
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Trip EV\"}".formatted(specId);
        return JsonPath.read(mvc.perform(postJson("/api/v1/vehicles", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static RequestBuilder postJson(String url, String token, String body) {
        return post(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
