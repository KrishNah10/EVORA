package com.evora.backend.api;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/**
 * {@code /api/v1/battery-insights}: read-only figures derived from the battery readings, each labelled with where it
 * comes from; state of health is never invented and efficiency is withheld when the readings cannot support it.
 */
class BatteryInsightApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String INSIGHTS = "/api/v1/battery-insights";

    @Autowired
    private VehicleBatterySpecRepository specs;

    private UUID specId;
    private String ownerToken;
    private String vehicleId;
    private Instant now;

    @BeforeEach
    void setUp() throws Exception {
        specId = specs.save(TestFixtures.spec()).getId(); // 40.5 kWh usable, 140 Wh/km catalogue
        ownerToken = bearer(newUser());
        vehicleId = createVehicle(ownerToken);
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    @Test
    void withoutReadingsOnlyTheCatalogueSpecIsReported() throws Exception {
        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.vehicleId").value(vehicleId))
                .andExpect(jsonPath("$.spec.batterySpecId").value(specId.toString()))
                .andExpect(jsonPath("$.spec.usableCapacityKwh").value(40.5))
                .andExpect(jsonPath("$.spec.catalogueEfficiencyWhPerKm").value(140))
                .andExpect(jsonPath("$.spec.provenance").value("CATALOGUE"))
                .andExpect(jsonPath("$.latestReading").value(nullValue()))
                .andExpect(jsonPath("$.stateOfHealth").value(nullValue()))
                .andExpect(jsonPath("$.window.readingCount").value(0))
                .andExpect(jsonPath("$.window.readingsBySource.MANUAL").value(0))
                .andExpect(jsonPath("$.window.readingsBySource.TELEMETRY_OBD").value(0))
                .andExpect(jsonPath("$.window.avgSocPct").value(nullValue()))
                .andExpect(jsonPath("$.window.efficiency.whPerKm").value(nullValue()))
                .andExpect(jsonPath("$.window.efficiency.provenance").value(nullValue()))
                .andExpect(jsonPath("$.window.efficiency.unavailableReason").value("NO_ENERGY_AND_DISTANCE_READINGS"));
    }

    @Test
    void telemetryOnlyEfficiencyIsMeasuredAndComparedWithTheCatalogue() throws Exception {
        upload(ownerToken,
                reading(now.minus(3, ChronoUnit.HOURS), "90", "TELEMETRY_OBD", ", \"distanceDeltaKm\": 12, \"energyConsumedKwh\": 1.8"),
                reading(now.minus(2, ChronoUnit.HOURS), "80", "TELEMETRY_OEM", ", \"distanceDeltaKm\": 8, \"energyConsumedKwh\": 1.2"),
                // No distance: counted as a reading, does not contribute to efficiency.
                reading(now.minus(1, ChronoUnit.HOURS), "70", "MANUAL", ", \"energyConsumedKwh\": 5"));

        // 3.0 kWh over 20 km = 150.0 Wh/km; (150 - 140) / 140 = +7.1 %.
        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.window.readingCount").value(3))
                .andExpect(jsonPath("$.window.readingsBySource.TELEMETRY_OBD").value(1))
                .andExpect(jsonPath("$.window.readingsBySource.TELEMETRY_OEM").value(1))
                .andExpect(jsonPath("$.window.readingsBySource.MANUAL").value(1))
                .andExpect(jsonPath("$.window.readingsBySource.ESTIMATED").value(0))
                .andExpect(jsonPath("$.window.minSocPct").value(70))
                .andExpect(jsonPath("$.window.maxSocPct").value(90))
                .andExpect(jsonPath("$.window.avgSocPct").value(80))
                .andExpect(jsonPath("$.window.efficiency.whPerKm").value(150.0))
                .andExpect(jsonPath("$.window.efficiency.provenance").value("MEASURED"))
                .andExpect(jsonPath("$.window.efficiency.contributingReadings").value(2))
                .andExpect(jsonPath("$.window.efficiency.distanceKm").value(20))
                .andExpect(jsonPath("$.window.efficiency.energyKwh").value(3))
                .andExpect(jsonPath("$.window.efficiency.vsCataloguePct").value(7.1))
                .andExpect(jsonPath("$.window.efficiency.unavailableReason").value(nullValue()))
                .andExpect(jsonPath("$.latestReading.socPct").value(70))
                .andExpect(jsonPath("$.latestReading.dataSource").value("MANUAL"))
                .andExpect(jsonPath("$.latestReading.provenance").value("USER_ENTERED"));
    }

    @Test
    void theWeakestContributorDecidesTheEfficiencyProvenance() throws Exception {
        upload(ownerToken,
                reading(now.minus(3, ChronoUnit.HOURS), "90", "TELEMETRY_OBD", ", \"distanceDeltaKm\": 10, \"energyConsumedKwh\": 1.4"),
                reading(now.minus(2, ChronoUnit.HOURS), "85", "MANUAL", ", \"distanceDeltaKm\": 10, \"energyConsumedKwh\": 1.4"));
        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.window.efficiency.whPerKm").value(140.0))
                .andExpect(jsonPath("$.window.efficiency.vsCataloguePct").value(0.0))
                .andExpect(jsonPath("$.window.efficiency.provenance").value("USER_ENTERED"));

        upload(ownerToken,
                reading(now.minus(1, ChronoUnit.HOURS), "80", "ESTIMATED", ", \"distanceDeltaKm\": 10, \"energyConsumedKwh\": 1.6"));
        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.window.efficiency.whPerKm").value(146.7))
                .andExpect(jsonPath("$.window.efficiency.provenance").value("ESTIMATED"))
                .andExpect(jsonPath("$.latestReading.provenance").value("ESTIMATED"));
    }

    @Test
    void stateOfHealthComesFromTheLatestReadingThatCarriesItAndIsNeverInvented() throws Exception {
        upload(ownerToken, reading(now.minus(2, ChronoUnit.HOURS), "60", "MANUAL", ""));
        summary("?vehicleId=" + vehicleId).andExpect(jsonPath("$.stateOfHealth").value(nullValue()));

        String sohReading = JsonPath.read(upload(ownerToken,
                        reading(now.minus(90, ChronoUnit.MINUTES), "58", "TELEMETRY_OBD", ", \"sohPct\": 96.2"))
                .andReturn().getResponse().getContentAsString(), "$.records[0].id");
        upload(ownerToken, reading(now.minus(1, ChronoUnit.HOURS), "55", "MANUAL", ""));

        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.latestReading.socPct").value(55))
                .andExpect(jsonPath("$.stateOfHealth.recordId").value(sohReading))
                .andExpect(jsonPath("$.stateOfHealth.sohPct").value(96.2))
                .andExpect(jsonPath("$.stateOfHealth.dataSource").value("TELEMETRY_OBD"))
                .andExpect(jsonPath("$.stateOfHealth.provenance").value("MEASURED"));
    }

    @Test
    void efficiencyIsWithheldBelowOneKilometre() throws Exception {
        upload(ownerToken,
                reading(now.minus(1, ChronoUnit.HOURS), "70", "TELEMETRY_OBD", ", \"distanceDeltaKm\": 0.6, \"energyConsumedKwh\": 0.2"));
        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.window.efficiency.whPerKm").value(nullValue()))
                .andExpect(jsonPath("$.window.efficiency.provenance").value(nullValue()))
                .andExpect(jsonPath("$.window.efficiency.contributingReadings").value(1))
                .andExpect(jsonPath("$.window.efficiency.distanceKm").value(0.6))
                .andExpect(jsonPath("$.window.efficiency.unavailableReason").value("DISTANCE_BELOW_MINIMUM"));
    }

    @Test
    void theWindowIsHalfOpenAndDefaultsToThirtyDays() throws Exception {
        Instant from = now.minus(2, ChronoUnit.HOURS);
        Instant to = now.minus(1, ChronoUnit.HOURS);
        upload(ownerToken,
                reading(now.minus(40, ChronoUnit.DAYS), "99", "MANUAL", ""),
                reading(from, "90", "MANUAL", ""),
                reading(to, "80", "MANUAL", ""));

        summary("?vehicleId=%s&from=%s&to=%s".formatted(vehicleId, from, to))
                .andExpect(jsonPath("$.from").value(from.toString()))
                .andExpect(jsonPath("$.to").value(to.toString()))
                .andExpect(jsonPath("$.window.readingCount").value(1))
                .andExpect(jsonPath("$.window.maxSocPct").value(90))
                // The latest reading is the latest overall, not limited to the window.
                .andExpect(jsonPath("$.latestReading.socPct").value(80));
        // Default window: the last 30 days, so the 40-day-old reading is outside it.
        summary("?vehicleId=" + vehicleId).andExpect(jsonPath("$.window.readingCount").value(2));
    }

    @Test
    void historyBucketsFollowTheProfileTimeZone() throws Exception {
        // 20:00 UTC is 01:30 the next day in Asia/Kolkata and 16:00 the same day in New York (EDT).
        Instant evening = Instant.parse("2026-03-10T20:00:00Z");
        upload(ownerToken,
                reading(evening, "80", "TELEMETRY_OBD", ", \"distanceDeltaKm\": 10, \"energyConsumedKwh\": 1.5, \"sohPct\": 97"),
                reading(evening.plus(1, ChronoUnit.HOURS), "70", "TELEMETRY_OBD", ", \"sohPct\": 96.5"),
                reading(Instant.parse("2026-03-12T06:00:00Z"), "60", "MANUAL", ""));
        String window = "?vehicleId=%s&from=2026-03-01T00:00:00Z&to=2026-04-01T00:00:00Z".formatted(vehicleId);

        history(window)
                .andExpect(jsonPath("$.bucket").value("DAY"))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.buckets", hasSize(2)))
                .andExpect(jsonPath("$.buckets[0].bucketStart").value("2026-03-11"))
                .andExpect(jsonPath("$.buckets[0].readingCount").value(2))
                .andExpect(jsonPath("$.buckets[0].avgSocPct").value(75))
                .andExpect(jsonPath("$.buckets[0].latestSohPct").value(96.5))
                .andExpect(jsonPath("$.buckets[0].efficiency.whPerKm").value(150.0))
                .andExpect(jsonPath("$.buckets[0].efficiency.provenance").value("MEASURED"))
                .andExpect(jsonPath("$.buckets[1].bucketStart").value("2026-03-12"))
                .andExpect(jsonPath("$.buckets[1].latestSohPct").value(nullValue()))
                .andExpect(jsonPath("$.buckets[1].efficiency.unavailableReason").value("NO_ENERGY_AND_DISTANCE_READINGS"));

        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"timezone\": \"America/New_York\"}"))
                .andExpect(status().isOk());
        history(window)
                .andExpect(jsonPath("$.timezone").value("America/New_York"))
                .andExpect(jsonPath("$.buckets[0].bucketStart").value("2026-03-10"))
                .andExpect(jsonPath("$.buckets[0].readingCount").value(2));

        // ISO weeks start on Monday: 2026-03-09 is a Monday.
        history(window + "&bucket=WEEK")
                .andExpect(jsonPath("$.bucket").value("WEEK"))
                .andExpect(jsonPath("$.buckets", hasSize(1)))
                .andExpect(jsonPath("$.buckets[0].bucketStart").value("2026-03-09"))
                .andExpect(jsonPath("$.buckets[0].readingCount").value(3));
        history(window + "&bucket=MONTH")
                .andExpect(jsonPath("$.buckets[0].bucketStart").value("2026-03-01"))
                .andExpect(jsonPath("$.buckets[0].minSocPct").value(60));
    }

    @Test
    void insightsAreOwnerScoped() throws Exception {
        upload(ownerToken, reading(now.minus(1, ChronoUnit.HOURS), "70", "MANUAL", ""));
        String otherToken = bearer(newUser());

        for (String path : List.of(INSIGHTS, INSIGHTS + "/history")) {
            mvc.perform(get(path + "?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, otherToken))
                    .andExpect(status().isNotFound());
            mvc.perform(get(path + "?vehicleId=" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, ownerToken))
                    .andExpect(status().isNotFound());
            mvc.perform(get(path + "?vehicleId=" + vehicleId))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE));
        }
    }

    @Test
    void aDeletedVehicleHasNoInsights() throws Exception {
        mvc.perform(delete("/api/v1/vehicles/" + vehicleId).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(get(INSIGHTS + "?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidQueriesAreRejected() throws Exception {
        expectBadRequest(INSIGHTS, "?vehicleId=%s&from=%s&to=%s".formatted(vehicleId, now, now), "to");
        expectBadRequest(INSIGHTS, "?vehicleId=%s&from=%s&to=%s"
                .formatted(vehicleId, now.minus(367, ChronoUnit.DAYS), now), "from");
        expectBadRequest(INSIGHTS + "/history", "?vehicleId=%s&from=%s"
                .formatted(vehicleId, now.plus(1, ChronoUnit.DAYS)), "to");
        mvc.perform(get(INSIGHTS + "/history?vehicleId=" + vehicleId + "&bucket=HOUR")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
        mvc.perform(get(INSIGHTS).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
        mvc.perform(get(INSIGHTS + "?vehicleId=not-a-uuid").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
    }

    private void expectBadRequest(String path, String query, String field) throws Exception {
        mvc.perform(get(path + query).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private ResultActions summary(String query) throws Exception {
        return mvc.perform(get(INSIGHTS + query).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk());
    }

    private ResultActions history(String query) throws Exception {
        return mvc.perform(get(INSIGHTS + "/history" + query).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk());
    }

    private String createVehicle(String token) throws Exception {
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Insight EV\"}".formatted(specId);
        return JsonPath.read(mvc.perform(postJson("/api/v1/vehicles", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String reading(Instant recordedAt, String soc, String source, String extra) {
        return "{\"vehicleId\": \"%s\", \"recordedAt\": \"%s\", \"socPct\": %s, \"dataSource\": \"%s\"%s}"
                .formatted(vehicleId, recordedAt, soc, source, extra);
    }

    private ResultActions upload(String token, String... readings) throws Exception {
        return mvc.perform(postJson("/api/v1/battery-records", token,
                        "{\"records\": [" + String.join(", ", List.of(readings)) + "]}"))
                .andExpect(status().isCreated());
    }

    private static RequestBuilder postJson(String url, String token, String body) {
        return post(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
