package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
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
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** {@code /api/v1/journeys}: ownership, vehicle checks, status rules, soft delete and route snapshots. */
class JourneyApiIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private VehicleBatterySpecRepository specs;

    private UUID specId;
    private String ownerToken;
    private String vehicleId;

    @BeforeEach
    void setUp() throws Exception {
        specId = specs.save(TestFixtures.spec()).getId();
        ownerToken = bearer(newUser());
        vehicleId = createVehicle(ownerToken);
    }

    @Test
    void createGetListWithDefaultsAndRoundedCoordinates() throws Exception {
        String id = createJourney(ownerToken, journeyBody(vehicleId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vehicleId").value(vehicleId))
                .andExpect(jsonPath("$.originName").value("Kochi"))
                .andExpect(jsonPath("$.originLatitude").value(9.931233))
                .andExpect(jsonPath("$.initialSocSource").value("MANUAL"))
                .andExpect(jsonPath("$.targetArrivalSocPct").value(15.0))
                .andExpect(jsonPath("$.journeyStatus").value("PLANNED"))
                .andExpect(jsonPath("$.offlineCreated").value(false))
                .andExpect(jsonPath("$.actualStartedAt").value(nullValue()))
                .andExpect(jsonPath("$.syncVersion").value(1))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("/api/v1/journeys/", "");

        mvc.perform(get("/api/v1/journeys").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/api/v1/journeys/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destinationName").value("Munnar"));
    }

    @Test
    void clientGeneratedIdReplaysIdenticalPayloadConflictsOnMismatchOrCrossUserAndGoes410WhenDeleted()
            throws Exception {
        UUID clientId = UUID.randomUUID();
        String body = journeyBody(vehicleId).replaceFirst("\\{", "{\"id\": \"" + clientId + "\", \"offlineCreated\": true, ");
        createJourney(ownerToken, body)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/journeys/" + clientId))
                .andExpect(jsonPath("$.offlineCreated").value(true));

        // Identical retry returns 200 OK + Idempotent-Replay: true
        createJourney(ownerToken, body)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(clientId.toString()));

        // Different payload with same ID -> 409
        createJourney(ownerToken, body.replace("Kochi", "Thrissur"))
                .andExpect(status().isConflict());

        // Cross-user same ID -> generic 409
        String otherToken = bearer(newUser());
        String otherVehicle = createVehicle(otherToken);
        createJourney(otherToken, journeyBody(otherVehicle).replaceFirst("\\{", "{\"id\": \"" + clientId + "\", "))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The request conflicts with existing data."));

        // Delete then retry -> 410 Gone
        mvc.perform(delete("/api/v1/journeys/" + clientId).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        createJourney(ownerToken, body)
                .andExpect(status().isGone());
    }

    @Test
    void journeyMustUseOneOfTheCallersOwnActiveVehicles() throws Exception {
        String otherToken = bearer(newUser());
        String othersVehicle = createVehicle(otherToken);

        createJourney(ownerToken, journeyBody(othersVehicle))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("vehicleId"))
                .andExpect(jsonPath("$.errors[0].message").value("does not reference one of your vehicles"));
        createJourney(ownerToken, journeyBody(UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("does not reference one of your vehicles"));

        mvc.perform(delete("/api/v1/vehicles/" + vehicleId).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        createJourney(ownerToken, journeyBody(vehicleId)).andExpect(status().isBadRequest());
    }

    @Test
    void anotherUsersJourneyIsIndistinguishableFromAMissingOne() throws Exception {
        String id = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        String otherToken = bearer(newUser());

        mvc.perform(get("/api/v1/journeys/" + id).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(patchJson("/api/v1/journeys/" + id, otherToken, "{\"expectedSyncVersion\": 1, \"title\": \"mine now\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/journeys/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/journeys/" + id + "/routes").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(postJson("/api/v1/journeys/" + id + "/routes", otherToken, routeBody("")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/journeys").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void statusMovesOnlyThroughAllowedTransitionsAndRecordsTimes() throws Exception {
        String id = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        String url = "/api/v1/journeys/" + id;

        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 1, \"journeyStatus\": \"COMPLETED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("journeyStatus"));

        String started = JsonPath.read(mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"journeyStatus\": \"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.journeyStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.actualStartedAt").value(notNullValue()))
                .andExpect(jsonPath("$.syncVersion").value(2))
                .andReturn().getResponse().getContentAsString(), "$.actualStartedAt");

        // Stale sync version returns 409 with current server record
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 1, \"title\": \"Stale\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.resourceType").value("JOURNEY"))
                .andExpect(jsonPath("$.currentSyncVersion").value(2))
                .andExpect(jsonPath("$.record.journeyStatus").value("ACTIVE"));

        // The trip plan is frozen once the journey has started; the title is not.
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 2, \"initialSocPct\": 70}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("initialSocPct"));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 2, \"title\": \"Hill run\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Hill run"));

        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 3, \"journeyStatus\": \"PAUSED\"}"))
                .andExpect(jsonPath("$.journeyStatus").value("PAUSED"));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 4, \"journeyStatus\": \"ACTIVE\"}"))
                .andExpect(jsonPath("$.actualStartedAt").value(started));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 5, \"journeyStatus\": \"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actualCompletedAt").value(notNullValue()))
                .andExpect(jsonPath("$.syncVersion").value(6));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 6, \"journeyStatus\": \"ACTIVE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("cannot change from COMPLETED to ACTIVE"));
    }

    @Test
    void timesObservedOfflineAreKeptButMustBeConsistent() throws Exception {
        String id = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        String url = "/api/v1/journeys/" + id;
        Instant startedOffline = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);

        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"journeyStatus\": \"ACTIVE\", \"actualStartedAt\": \"%s\"}"
                        .formatted(startedOffline)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actualStartedAt").value(startedOffline.toString()));
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 2, \"journeyStatus\": \"COMPLETED\", \"actualCompletedAt\": \"%s\"}"
                        .formatted(startedOffline.minus(1, ChronoUnit.HOURS))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("actualCompletedAt"));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 2, \"actualCompletedAt\": \"%s\"}"
                        .formatted(Instant.now().plus(1, ChronoUnit.DAYS))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("must not be in the future"));
        // Nothing from the rejected requests was stored.
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$.journeyStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.actualCompletedAt").value(nullValue()));
    }

    @Test
    void invalidJourneysAreRejectedWithTheOffendingField() throws Exception {
        expectFieldError(journeyBody(vehicleId).replace("9.93123349", "91"), "originLatitude");
        expectFieldError(journeyBody(vehicleId).replace("\"Kochi\"", "\"  \""), "originName");
        expectFieldError(journeyBody(vehicleId).replace("\"initialSocPct\": 82.5", "\"initialSocPct\": 100.5"),
                "initialSocPct");
        expectFieldError(journeyBody(vehicleId).replace("\"initialSocPct\": 82.5", "\"initialSocPct\": 82.555"),
                "initialSocPct");
    }

    @Test
    void deleteLeavesATombstoneThatIsNoLongerVisible() throws Exception {
        String id = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        mvc.perform(delete("/api/v1/journeys/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expectedSyncVersion"));
        mvc.perform(delete("/api/v1/journeys/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/journeys/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/journeys/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        assertThat(DATABASE.jdbc().queryForObject(
                "SELECT deleted_at IS NOT NULL AND sync_version = 2 FROM evora.journeys WHERE id = ?::uuid",
                Boolean.class, id)).isTrue();
    }

    @Test
    void targetArrivalBelowReserveWarnsWithoutMutatingJourney() throws Exception {
        String belowReserve = journeyBody(vehicleId).replaceFirst(
                "\"initialSocPct\": 82.5",
                "\"initialSocPct\": 82.5, \"targetArrivalSocPct\": 10.0");
        createJourney(ownerToken, belowReserve)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetArrivalSocPct").value(10.0))
                .andExpect(jsonPath("$.vehicleMinReserveSocPct").value(15.0))
                .andExpect(jsonPath("$.targetBelowReserveWarning").value(true));
    }

    @Test
    void routesAreVersionedWithSchemaV1WaypointsAndExactlyOneIsSelected() throws Exception {
        String id = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        String routes = "/api/v1/journeys/" + id + "/routes";

        String validWaypoints = """
                , "waypointsSummary": {"schemaVersion": 1, "waypoints": [
                  {"sequence": 0, "type": "ORIGIN", "latitude": 9.931233, "longitude": 76.267304, "name": "Kochi"},
                  {"sequence": 1, "type": "CHARGING_STOP", "latitude": 10.015, "longitude": 76.78, "name": "Adimali", "chargeDurationMinutes": 20},
                  {"sequence": 2, "type": "DESTINATION", "latitude": 10.0889, "longitude": 77.0595, "name": "Munnar"}
                ]}""";
        String first = routeId(mvc.perform(postJson(routes, ownerToken, routeBody(validWaypoints)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.routeVersion").value(1))
                .andExpect(jsonPath("$.selected").value(true))
                .andExpect(jsonPath("$.confidenceLevel").value("MEDIUM"))
                .andExpect(jsonPath("$.waypointsSummary.schemaVersion").value(1))
                .andExpect(jsonPath("$.waypointsSummary.waypoints[1].name").value("Adimali")));
        String second = routeId(mvc.perform(postJson(routes, ownerToken, routeBody(", \"selected\": false")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.routeVersion").value(2))
                .andExpect(jsonPath("$.selected").value(false))
                .andExpect(jsonPath("$.waypointsSummary").value(nullValue())));

        mvc.perform(post(routes + "/" + second + "/select").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selected").value(true))
                .andExpect(jsonPath("$.syncVersion").value(2));
        mvc.perform(get(routes).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[0].selected").value(false))
                .andExpect(jsonPath("$[1].selected").value(true));
        mvc.perform(get(routes + "/" + first).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routeVersion").value(1));
        mvc.perform(get(routes + "/" + first).header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isNotFound());
        mvc.perform(post(routes + "/" + UUID.randomUUID() + "/select").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidRoutesAndRoutesOnFinishedJourneysAreRejected() throws Exception {
        String id = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        String routes = "/api/v1/journeys/" + id + "/routes";

        mvc.perform(postJson(routes, ownerToken, routeBody(", \"waypointsSummary\": \"just text\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("waypointsSummary"));
        mvc.perform(postJson(routes, ownerToken, routeBody("""
                        , "waypointsSummary": {"schemaVersion": 99, "waypoints": [
                          {"sequence": 0, "type": "ORIGIN", "latitude": 10, "longitude": 76},
                          {"sequence": 1, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                        ]}""")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("waypointsSummary.schemaVersion"));
        mvc.perform(postJson(routes, ownerToken, routeBody("")
                .replace("\"totalDistanceKm\": 128.4", "\"totalDistanceKm\": -1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("totalDistanceKm"));

        mvc.perform(patchJson("/api/v1/journeys/" + id, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"journeyStatus\": \"CANCELLED\"}"))
                .andExpect(status().isOk());
        mvc.perform(postJson(routes, ownerToken, routeBody("")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("journeyStatus"));
    }

    @Test
    void routeCreateWithClientIdSupportsIdempotentReplayAndRejectsConflicts() throws Exception {
        String journey = journeyId(createJourney(ownerToken, journeyBody(vehicleId)));
        String routes = "/api/v1/journeys/" + journey + "/routes";
        UUID clientRouteId = UUID.randomUUID();
        String routeJson = routeBody(", \"id\": \"" + clientRouteId + "\", \"encodedPolyline\": \"abc\"");

        mvc.perform(postJson(routes, ownerToken, routeJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(clientRouteId.toString()));

        mvc.perform(postJson(routes, ownerToken, routeJson))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(clientRouteId.toString()));

        mvc.perform(postJson(routes, ownerToken, routeJson.replace("\"abc\"", "\"xyz\"")))
                .andExpect(status().isConflict());

        String otherToken = bearer(newUser());
        String otherJourney = journeyId(createJourney(otherToken, journeyBody(createVehicle(otherToken))));
        mvc.perform(postJson("/api/v1/journeys/" + otherJourney + "/routes", otherToken, routeJson))
                .andExpect(status().isConflict());
    }

    private String createVehicle(String token) throws Exception {
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Trip EV\"}".formatted(specId);
        return JsonPath.read(mvc.perform(postJson("/api/v1/vehicles", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String journeyBody(String vehicle) {
        return """
                {"vehicleId": "%s", "originName": "Kochi", "originLatitude": 9.93123349, "originLongitude": 76.26730412,
                 "destinationName": "Munnar", "destinationLatitude": 10.0889, "destinationLongitude": 77.0595,
                 "initialSocPct": 82.5}
                """.formatted(vehicle);
    }

    private static String routeBody(String extra) {
        return """
                {"routeSource": "OFFLINE_CACHE", "totalDistanceKm": 128.4, "estimatedDurationMinutes": 215,
                 "estimatedEnergyKwh": 21.75, "estimatedArrivalSocPct": 31.25, "predictedChargingStops": 1%s}
                """.formatted(extra);
    }

    private ResultActions createJourney(String token, String body) throws Exception {
        return mvc.perform(postJson("/api/v1/journeys", token, body));
    }

    private static String journeyId(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String routeId(ResultActions created) throws Exception {
        return JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void expectFieldError(String body, String field) throws Exception {
        createJourney(ownerToken, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private static org.springframework.test.web.servlet.RequestBuilder postJson(String url, String token, String body) {
        return post(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static org.springframework.test.web.servlet.RequestBuilder patchJson(String url, String token, String body) {
        return patch(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
