package com.evora.backend.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.dto.battery.CreateBatteryRecordsRequest;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/** {@code /api/v1/battery-records}: batch upload, safe retries, ownership of every link, and time-ordered reads. */
class BatteryRecordApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String RECORDS = "/api/v1/battery-records";

    @Autowired
    private VehicleBatterySpecRepository specs;

    private UUID specId;
    private String ownerToken;
    private String vehicleId;
    private Instant now;

    @BeforeEach
    void setUp() throws Exception {
        specId = specs.save(TestFixtures.spec()).getId();
        ownerToken = bearer(newUser());
        vehicleId = createVehicle(ownerToken);
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    @Test
    void batchIsStoredInRequestOrderWithRoundedCoordinates() throws Exception {
        upload(ownerToken,
                reading(vehicleId, now.minus(2, ChronoUnit.HOURS), "81.50",
                        ", \"dataSource\": \"TELEMETRY_OBD\", \"sohPct\": 96.2, \"odometerKm\": 12034.5,"
                                + " \"latitude\": 12.97159912, \"longitude\": 77.59456649, \"batteryTempCelsius\": -3.5"),
                reading(vehicleId, now.minus(1, ChronoUnit.HOURS), "74", ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.records", hasSize(2)))
                .andExpect(jsonPath("$.records[0].socPct").value(81.5))
                .andExpect(jsonPath("$.records[0].dataSource").value("TELEMETRY_OBD"))
                .andExpect(jsonPath("$.records[0].recordedAt").value(now.minus(2, ChronoUnit.HOURS).toString()))
                .andExpect(jsonPath("$.records[0].latitude").value(12.971599))
                .andExpect(jsonPath("$.records[0].longitude").value(77.594566))
                .andExpect(jsonPath("$.records[0].batteryTempCelsius").value(-3.5))
                .andExpect(jsonPath("$.records[1].socPct").value(74))
                .andExpect(jsonPath("$.records[1].dataSource").value("MANUAL"))
                .andExpect(jsonPath("$.records[1].journeyId").value(nullValue()));
    }

    @Test
    void retryingAnUploadReturnsWhatWasStoredAndAddsOnlyNewReadings() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        upload(ownerToken,
                reading(vehicleId, now.minus(3, ChronoUnit.MINUTES), "60", idField(first)),
                reading(vehicleId, now.minus(2, ChronoUnit.MINUTES), "59", idField(second)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(2));

        // Same ids again (one with a changed value) plus one new reading.
        upload(ownerToken,
                reading(vehicleId, now.minus(3, ChronoUnit.MINUTES), "10", idField(first)),
                reading(vehicleId, now.minus(2, ChronoUnit.MINUTES), "59", idField(second)),
                reading(vehicleId, now.minus(1, ChronoUnit.MINUTES), "58", ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.records", hasSize(3)))
                .andExpect(jsonPath("$.records[0].id").value(first.toString()))
                .andExpect(jsonPath("$.records[0].socPct").value(60));

        list("?vehicleId=" + vehicleId).andExpect(jsonPath("$.records", hasSize(3)));
    }

    @Test
    void anotherUsersIdConflictsAndTheWholeBatchIsRejected() throws Exception {
        UUID taken = UUID.randomUUID();
        upload(ownerToken, reading(vehicleId, now, "50", idField(taken))).andExpect(status().isCreated());

        String otherToken = bearer(newUser());
        String othersVehicle = createVehicle(otherToken);
        upload(otherToken,
                reading(othersVehicle, now, "90", ""),
                reading(othersVehicle, now, "91", idField(taken)))
                .andExpect(status().isConflict());
        mvc.perform(get(RECORDS + "?vehicleId=" + othersVehicle).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(jsonPath("$.records", hasSize(0)));
        mvc.perform(get(RECORDS + "/" + taken).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$.socPct").value(50));
    }

    @Test
    void aFullBatchOf500ReadingsIsStored() throws Exception {
        Instant start = now.minus(10, ChronoUnit.HOURS);
        String[] readings = IntStream.range(0, CreateBatteryRecordsRequest.MAX_RECORDS)
                .mapToObj(i -> reading(vehicleId, start.plus(i, ChronoUnit.MINUTES),
                        String.valueOf(100 - i / 10), ", \"distanceDeltaKm\": 0.85, \"energyConsumedKwh\": 0.121"))
                .toArray(String[]::new);
        upload(ownerToken, readings)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(500))
                .andExpect(jsonPath("$.records", hasSize(500)));
        list("?vehicleId=%s&from=%s&limit=2000".formatted(vehicleId, start))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.records", hasSize(500)))
                .andExpect(jsonPath("$.records[0].recordedAt").value(start.toString()))
                .andExpect(jsonPath("$.records[499].socPct").value(51));
    }

    @Test
    void repeatedIdInOneBatchIsRejected() throws Exception {
        UUID id = UUID.randomUUID();
        upload(ownerToken, reading(vehicleId, now, "50", idField(id)), reading(vehicleId, now, "49", idField(id)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("records[1].id"));
    }

    @Test
    void everyLinkMustBeTheCallersOwn() throws Exception {
        String otherToken = bearer(newUser());
        String othersVehicle = createVehicle(otherToken);
        String othersJourney = createJourney(otherToken, othersVehicle);
        String journey = createJourney(ownerToken, vehicleId);
        String route = createRoute(ownerToken, journey);
        String otherJourneysRoute = createRoute(otherToken, othersJourney);

        expectFieldError("records[1].vehicleId", reading(vehicleId, now, "50", ""), reading(othersVehicle, now, "50", ""));
        // The valid first reading of the rejected batch was not stored either.
        list("?vehicleId=" + vehicleId).andExpect(jsonPath("$.records", hasSize(0)));
        expectFieldError("records[0].journeyId", reading(vehicleId, now, "50", journeyField(othersJourney)));
        expectFieldError("records[0].journeyRouteId",
                reading(vehicleId, now, "50", ", \"journeyRouteId\": \"" + route + "\""));
        expectFieldError("records[0].journeyRouteId", reading(vehicleId, now, "50",
                journeyField(journey) + ", \"journeyRouteId\": \"" + otherJourneysRoute + "\""));

        upload(ownerToken, reading(vehicleId, now, "50", journeyField(journey) + ", \"journeyRouteId\": \"" + route + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.records[0].journeyId").value(journey))
                .andExpect(jsonPath("$.records[0].journeyRouteId").value(route));
    }

    @Test
    void invalidReadingsAreRejectedWithTheOffendingField() throws Exception {
        expectFieldError("records[0].socPct", reading(vehicleId, now, "100.01", ""));
        expectFieldError("records[0].socPct", "{\"vehicleId\": \"%s\", \"recordedAt\": \"%s\", \"dataSource\": \"MANUAL\"}"
                .formatted(vehicleId, now));
        expectFieldError("records[0].energyConsumedKwh", reading(vehicleId, now, "50", ", \"energyConsumedKwh\": -0.5"));
        expectFieldError("records[0].longitude", reading(vehicleId, now, "50", ", \"latitude\": 12.9"));
        expectFieldError("records[0].recordedAt", reading(vehicleId, now.plus(1, ChronoUnit.DAYS), "50", ""));
        expectUploadError("{\"records\": []}", "records");
        String tooMany = IntStream.rangeClosed(0, 500).mapToObj(i -> reading(vehicleId, now, "50", ""))
                .collect(Collectors.joining(", "));
        expectUploadError("{\"records\": [" + tooMany + "]}", "records");
    }

    @Test
    void vehicleReadingsComeOldestFirstWithinTheWindow() throws Exception {
        Instant threeDaysAgo = now.minus(3, ChronoUnit.DAYS);
        Instant twoDaysAgo = now.minus(2, ChronoUnit.DAYS);
        Instant hourAgo = now.minus(1, ChronoUnit.HOURS);
        upload(ownerToken,
                reading(vehicleId, hourAgo, "40", ""),
                reading(vehicleId, now.minus(10, ChronoUnit.DAYS), "99", ""),
                reading(vehicleId, threeDaysAgo, "70", ""),
                reading(vehicleId, twoDaysAgo, "65", "")).andExpect(status().isCreated());

        list("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.records[*].recordedAt",
                        contains(threeDaysAgo.toString(), twoDaysAgo.toString(), hourAgo.toString())));
        list("?vehicleId=%s&from=%s&to=%s".formatted(vehicleId, threeDaysAgo, twoDaysAgo))
                .andExpect(jsonPath("$.records[*].socPct", contains(70.0)));
        list("?vehicleId=%s&from=%s&limit=2".formatted(vehicleId, now.minus(30, ChronoUnit.DAYS)))
                .andExpect(jsonPath("$.truncated").value(true))
                .andExpect(jsonPath("$.records[*].socPct", contains(99.0, 70.0)));
        mvc.perform(get(RECORDS + "?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records", hasSize(0)));
    }

    @Test
    void journeyReadingsComeOldestFirst() throws Exception {
        String journey = createJourney(ownerToken, vehicleId);
        upload(ownerToken,
                reading(vehicleId, now.minus(5, ChronoUnit.MINUTES), "62", journeyField(journey)),
                reading(vehicleId, now.minus(20, ChronoUnit.MINUTES), "66", journeyField(journey)),
                reading(vehicleId, now.minus(10, ChronoUnit.MINUTES), "80", "")).andExpect(status().isCreated());

        list("?journeyId=" + journey).andExpect(jsonPath("$.records[*].socPct", contains(66.0, 62.0)));
        mvc.perform(get(RECORDS + "?journeyId=" + journey).header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(jsonPath("$.records", hasSize(0)));
    }

    @Test
    void invalidQueriesAreRejectedWithTheOffendingParameter() throws Exception {
        String journey = UUID.randomUUID().toString();
        expectQueryError("", "vehicleId");
        expectQueryError("?vehicleId=%s&journeyId=%s".formatted(vehicleId, journey), "vehicleId");
        expectQueryError("?journeyId=%s&from=%s".formatted(journey, now), "from");
        expectQueryError("?vehicleId=%s&from=%s&to=%s".formatted(vehicleId, now, now), "to");
        expectQueryError("?vehicleId=%s&limit=0".formatted(vehicleId), "limit");
        expectQueryError("?vehicleId=%s&limit=2001".formatted(vehicleId), "limit");
        mvc.perform(get(RECORDS + "?vehicleId=" + vehicleId + "&from=yesterday").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void latestIsTheMostRecentReadingOfTheCallersVehicle() throws Exception {
        mvc.perform(get(RECORDS + "/latest?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        upload(ownerToken,
                reading(vehicleId, now.minus(1, ChronoUnit.MINUTES), "45", ""),
                reading(vehicleId, now.minus(30, ChronoUnit.MINUTES), "55", "")).andExpect(status().isCreated());

        mvc.perform(get(RECORDS + "/latest?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.socPct").value(45));
        mvc.perform(get(RECORDS + "/latest?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isNotFound());
    }

    @Test
    void readingsAreOwnerScopedAndAppendOnly() throws Exception {
        String id = JsonPath.read(upload(ownerToken, reading(vehicleId, now, "50", ""))
                .andReturn().getResponse().getContentAsString(), "$.records[0].id");
        mvc.perform(get(RECORDS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        mvc.perform(get(RECORDS + "/" + id).header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isNotFound());
        mvc.perform(delete(RECORDS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isMethodNotAllowed());
    }

    private String createVehicle(String token) throws Exception {
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Logger EV\"}".formatted(specId);
        return JsonPath.read(mvc.perform(postJson("/api/v1/vehicles", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String createJourney(String token, String vehicle) throws Exception {
        String body = """
                {"vehicleId": "%s", "originName": "Chennai", "originLatitude": 13.0827, "originLongitude": 80.2707,
                 "destinationName": "Puducherry", "destinationLatitude": 11.9416, "destinationLongitude": 79.8083,
                 "initialSocPct": 88}
                """.formatted(vehicle);
        return JsonPath.read(mvc.perform(postJson("/api/v1/journeys", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String createRoute(String token, String journey) throws Exception {
        String body = """
                {"routeSource": "ONLINE_PLANNER", "totalDistanceKm": 151.2, "estimatedDurationMinutes": 190,
                 "estimatedEnergyKwh": 22.1, "estimatedArrivalSocPct": 41}
                """;
        return JsonPath.read(mvc.perform(postJson("/api/v1/journeys/" + journey + "/routes", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String reading(String vehicle, Instant recordedAt, String soc, String extra) {
        String json = "{\"vehicleId\": \"%s\", \"recordedAt\": \"%s\", \"socPct\": %s%s}"
                .formatted(vehicle, recordedAt, soc, extra);
        return json.contains("\"dataSource\"") ? json : json.replaceFirst("\\{", "{\"dataSource\": \"MANUAL\", ");
    }

    private static String idField(UUID id) {
        return ", \"id\": \"" + id + "\"";
    }

    private static String journeyField(String journey) {
        return ", \"journeyId\": \"" + journey + "\"";
    }

    private ResultActions upload(String token, String... readings) throws Exception {
        return mvc.perform(postJson(RECORDS, token, "{\"records\": [" + String.join(", ", List.of(readings)) + "]}"));
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(RECORDS + query).header(HttpHeaders.AUTHORIZATION, ownerToken)).andExpect(status().isOk());
    }

    private void expectFieldError(String field, String... readings) throws Exception {
        upload(ownerToken, readings)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private void expectUploadError(String body, String field) throws Exception {
        mvc.perform(postJson(RECORDS, ownerToken, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private void expectQueryError(String query, String field) throws Exception {
        mvc.perform(get(RECORDS + query).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private static RequestBuilder postJson(String url, String token, String body) {
        return post(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
