package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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

import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.repository.ChargingConnectorRepository;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/** {@code /api/v1/charging-sessions}: ownership, catalog links, status rules, offline times and soft delete. */
class ChargingSessionApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String SESSIONS = "/api/v1/charging-sessions";

    @Autowired
    private VehicleBatterySpecRepository specs;
    @Autowired
    private ChargingStationRepository stations;
    @Autowired
    private ChargingConnectorRepository connectors;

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
    void createGetListWithDefaults() throws Exception {
        String id = create(ownerToken, body(vehicleId, ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vehicleId").value(vehicleId))
                .andExpect(jsonPath("$.sessionStatus").value("PLANNED"))
                .andExpect(jsonPath("$.dataSource").value("MANUAL"))
                .andExpect(jsonPath("$.startedAt").value(nullValue()))
                .andExpect(jsonPath("$.journeyId").value(nullValue()))
                .andExpect(jsonPath("$.syncVersion").value(1))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace(SESSIONS + "/", "");

        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get(SESSIONS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void clientGeneratedIdReplaysIdenticalPayloadConflictsOnMismatchOrOtherUserAndGoes410WhenDeleted()
            throws Exception {
        UUID clientId = UUID.randomUUID();
        String body = body(vehicleId, ", \"id\": \"" + clientId + "\"");
        create(ownerToken, body)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, SESSIONS + "/" + clientId));
        create(ownerToken, body)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(clientId.toString()));
        create(ownerToken, body(vehicleId, ", \"id\": \"" + clientId + "\", \"adHocLocationName\": \"Changed\""))
                .andExpect(status().isConflict());
        // Reusing someone else's id conflicts too, without revealing or touching their session.
        String otherToken = bearer(newUser());
        create(otherToken, body(createVehicle(otherToken), ", \"id\": \"" + clientId + "\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The request conflicts with existing data."));

        mvc.perform(delete(SESSIONS + "/" + clientId).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        create(ownerToken, body)
                .andExpect(status().isGone());
    }

    @Test
    void vehicleAndJourneyMustBeTheCallersOwn() throws Exception {
        String otherToken = bearer(newUser());
        String othersVehicle = createVehicle(otherToken);
        String othersJourney = createJourney(otherToken, othersVehicle);

        create(ownerToken, body(othersVehicle, ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("vehicleId"))
                .andExpect(jsonPath("$.errors[0].message").value("does not reference one of your vehicles"));
        create(ownerToken, body(vehicleId, ", \"journeyId\": \"" + othersJourney + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("journeyId"))
                .andExpect(jsonPath("$.errors[0].message").value("does not reference one of your journeys"));

        String deletedJourney = createJourney(ownerToken, vehicleId);
        mvc.perform(delete("/api/v1/journeys/" + deletedJourney).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        create(ownerToken, body(vehicleId, ", \"journeyId\": \"" + deletedJourney + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("journeyId"));

        String id = sessionId(create(ownerToken, body(vehicleId, "")));
        mvc.perform(patchJson(SESSIONS + "/" + id, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"vehicleId\": \"" + othersVehicle + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("vehicleId"));
    }

    @Test
    void connectorMustBelongToTheStation() throws Exception {
        ChargingStation station = stations.saveAndFlush(TestFixtures.station());
        ChargingConnector ccs = connectors.saveAndFlush(TestFixtures.connector(station.getId(), "1"));
        ChargingConnector type2 = connectors.saveAndFlush(TestFixtures.connector(station.getId(), "2"));
        ChargingStation other = stations.saveAndFlush(TestFixtures.station());
        ChargingConnector elsewhere = connectors.saveAndFlush(TestFixtures.connector(other.getId(), "1"));

        expectFieldError(body(vehicleId, ", \"connectorId\": \"" + ccs.getId() + "\""), "connectorId");
        expectFieldError(body(vehicleId, ", \"stationId\": \"" + UUID.randomUUID() + "\""), "stationId");
        expectFieldError(body(vehicleId, ", \"stationId\": \"%s\", \"connectorId\": \"%s\""
                .formatted(station.getId(), elsewhere.getId())), "connectorId");

        String id = sessionId(create(ownerToken, body(vehicleId, ", \"stationId\": \"%s\", \"connectorId\": \"%s\""
                .formatted(station.getId(), ccs.getId()))));
        String url = SESSIONS + "/" + id;

        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"connectorId\": \"" + type2.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stationId").value(station.getId().toString()))
                .andExpect(jsonPath("$.connectorId").value(type2.getId().toString()));
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 2, \"connectorId\": \"" + elsewhere.getId() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("connectorId"));
        // A new station without a connector drops the old station's connector.
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 2, \"stationId\": \"" + other.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stationId").value(other.getId().toString()))
                .andExpect(jsonPath("$.connectorId").value(nullValue()));
    }

    @Test
    void linksCanBeReplacedButAPartialUpdateNeverDropsThem() throws Exception {
        ChargingStation station = stations.saveAndFlush(TestFixtures.station());
        ChargingConnector connector = connectors.saveAndFlush(TestFixtures.connector(station.getId(), "1"));
        String firstJourney = createJourney(ownerToken, vehicleId);
        String secondJourney = createJourney(ownerToken, vehicleId);
        Instant editedOffline = Instant.now().minus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        String url = SESSIONS + "/" + sessionId(create(ownerToken, body(vehicleId,
                ", \"journeyId\": \"%s\", \"stationId\": \"%s\", \"connectorId\": \"%s\""
                        .formatted(firstJourney, station.getId(), connector.getId()))));

        // Unrelated edits keep every link and advance the sync metadata.
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"peakPowerKw\": 47.5, \"clientUpdatedAt\": \"%s\"}"
                        .formatted(editedOffline)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.journeyId").value(firstJourney))
                .andExpect(jsonPath("$.stationId").value(station.getId().toString()))
                .andExpect(jsonPath("$.connectorId").value(connector.getId().toString()))
                .andExpect(jsonPath("$.clientUpdatedAt").value(editedOffline.toString()))
                .andExpect(jsonPath("$.syncVersion").value(2));
        // An explicit null is "unchanged", not "remove".
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 2, \"journeyId\": null, \"stationId\": null, \"connectorId\": null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.journeyId").value(firstJourney))
                .andExpect(jsonPath("$.connectorId").value(connector.getId().toString()));
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 3, \"journeyId\": \"" + secondJourney + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.journeyId").value(secondJourney))
                .andExpect(jsonPath("$.stationId").value(station.getId().toString()))
                .andExpect(jsonPath("$.syncVersion").value(4));
        mvc.perform(get(SESSIONS + "?journeyId=" + firstJourney).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get(SESSIONS + "?journeyId=" + secondJourney).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void anotherUsersSessionIsIndistinguishableFromAMissingOne() throws Exception {
        String id = sessionId(create(ownerToken, body(vehicleId, "")));
        String otherToken = bearer(newUser());

        mvc.perform(get(SESSIONS + "/" + id).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(patchJson(SESSIONS + "/" + id, otherToken,
                        "{\"expectedSyncVersion\": 1, \"totalCostInr\": 1}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete(SESSIONS + "/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void statusMovesOnlyThroughAllowedTransitionsAndRecordsTimes() throws Exception {
        String url = SESSIONS + "/" + sessionId(create(ownerToken, body(vehicleId, "")));

        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 1, \"sessionStatus\": \"COMPLETED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("cannot change from PLANNED to COMPLETED"));
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"sessionStatus\": \"IN_PROGRESS\", \"startSocPct\": 18.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.startedAt").value(notNullValue()))
                .andExpect(jsonPath("$.endedAt").value(nullValue()))
                .andExpect(jsonPath("$.syncVersion").value(2));
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 2, \"sessionStatus\": \"COMPLETED\", \"endSocPct\": 80,"
                        + " \"energyDeliveredKwh\": 24.375, \"peakPowerKw\": 58.4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.endedAt").value(notNullValue()))
                .andExpect(jsonPath("$.energyDeliveredKwh").value(24.375))
                .andExpect(jsonPath("$.syncVersion").value(3));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 3, \"sessionStatus\": \"IN_PROGRESS\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("cannot change from COMPLETED to IN_PROGRESS"));
        // The receipt arrives after the session: measurements stay correctable.
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 3, \"totalCostInr\": 512.40, \"dataSource\": \"CPO_RECEIPT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCostInr").value(512.4))
                .andExpect(jsonPath("$.dataSource").value("CPO_RECEIPT"))
                .andExpect(jsonPath("$.startSocPct").value(18.5))
                .andExpect(jsonPath("$.syncVersion").value(4));
        // Stale OCC conflict returns current server record
        mvc.perform(patchJson(url, ownerToken,
                        "{\"expectedSyncVersion\": 2, \"totalCostInr\": 999.00}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.resourceType").value("CHARGING_SESSION"))
                .andExpect(jsonPath("$.currentSyncVersion").value(4))
                .andExpect(jsonPath("$.record.totalCostInr").value(512.4));
    }

    @Test
    void plannedSessionThatNeverStartedEndsWithoutTimes() throws Exception {
        String url = SESSIONS + "/" + sessionId(create(ownerToken, body(vehicleId, "")));
        mvc.perform(patchJson(url, ownerToken, "{\"expectedSyncVersion\": 1, \"sessionStatus\": \"FAILED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("FAILED"))
                .andExpect(jsonPath("$.startedAt").value(nullValue()))
                .andExpect(jsonPath("$.endedAt").value(nullValue()));
    }

    @Test
    void sessionsLoggedAfterTheFactKeepTheirTimesButMustBeConsistent() throws Exception {
        Instant started = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        Instant ended = started.plus(40, ChronoUnit.MINUTES);
        String id = sessionId(create(ownerToken, body(vehicleId,
                ", \"sessionStatus\": \"COMPLETED\", \"startedAt\": \"%s\", \"endedAt\": \"%s\", \"adHocLocationName\": \" Home wall box \""
                        .formatted(started, ended))));
        mvc.perform(get(SESSIONS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$.sessionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.startedAt").value(started.toString()))
                .andExpect(jsonPath("$.endedAt").value(ended.toString()))
                .andExpect(jsonPath("$.adHocLocationName").value("Home wall box"));

        expectFieldError(body(vehicleId, ", \"startedAt\": \"%s\", \"endedAt\": \"%s\"".formatted(ended, started)),
                "endedAt");
        expectFieldError(body(vehicleId, ", \"startedAt\": \"%s\"".formatted(Instant.now().plus(1, ChronoUnit.DAYS))),
                "startedAt");
        mvc.perform(patchJson(SESSIONS + "/" + id, ownerToken,
                        "{\"expectedSyncVersion\": 1, \"endedAt\": \"%s\"}".formatted(started.minus(1, ChronoUnit.MINUTES))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("endedAt"));
        mvc.perform(get(SESSIONS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$.endedAt").value(ended.toString()))
                .andExpect(jsonPath("$.syncVersion").value(1));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "soc above 100        | , \"startSocPct\": 100.5           | startSocPct",
            "soc too precise      | , \"endSocPct\": 50.125            | endSocPct",
            "negative energy      | , \"energyDeliveredKwh\": -1       | energyDeliveredKwh",
            "power too precise    | , \"peakPowerKw\": 50.125          | peakPowerKw",
            "negative cost        | , \"totalCostInr\": -0.01          | totalCostInr",
            "location too long    | , \"adHocLocationName\": \"%s\"   | adHocLocationName"})
    void invalidSessionsAreRejectedWithTheOffendingField(String label, String extra, String field) throws Exception {
        expectFieldError(body(vehicleId, extra.formatted("x".repeat(161))), field);
    }

    @Test
    void missingRequiredFieldsAreRejected() throws Exception {
        expectFieldError("{\"vehicleId\": \"" + vehicleId + "\"}", "dataSource");
        expectFieldError("{\"dataSource\": \"MANUAL\"}", "vehicleId");
    }

    @Test
    void listIsMostRecentFirstAndCanBeNarrowedToOneJourney() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String journey = createJourney(ownerToken, vehicleId);
        String early = sessionId(create(ownerToken, body(vehicleId, ", \"journeyId\": \"%s\", \"startedAt\": \"%s\""
                .formatted(journey, now.minus(3, ChronoUnit.HOURS)))));
        String late = sessionId(create(ownerToken, body(vehicleId, ", \"journeyId\": \"%s\", \"startedAt\": \"%s\""
                .formatted(journey, now.minus(1, ChronoUnit.HOURS)))));
        String plannedStop = sessionId(create(ownerToken, body(vehicleId, ", \"journeyId\": \"" + journey + "\"")));
        String unrelated = sessionId(create(ownerToken, body(vehicleId, ", \"startedAt\": \"%s\""
                .formatted(now.minus(2, ChronoUnit.HOURS)))));

        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$[*].id", contains(plannedStop, late, unrelated, early)));
        mvc.perform(get(SESSIONS + "?journeyId=" + journey).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$[*].id", contains(early, late, plannedStop)));
        mvc.perform(get(SESSIONS + "?journeyId=" + journey).header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void deleteLeavesATombstoneThatIsNoLongerVisible() throws Exception {
        String id = sessionId(create(ownerToken, body(vehicleId, "")));
        mvc.perform(delete(SESSIONS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expectedSyncVersion"));
        mvc.perform(delete(SESSIONS + "/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(get(SESSIONS + "/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(delete(SESSIONS + "/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        assertThat(DATABASE.jdbc().queryForObject(
                "SELECT deleted_at IS NOT NULL AND sync_version = 2 FROM evora.charging_sessions WHERE id = ?::uuid",
                Boolean.class, id)).isTrue();
    }

    private String createVehicle(String token) throws Exception {
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Charging EV\"}".formatted(specId);
        return JsonPath.read(mvc.perform(postJson("/api/v1/vehicles", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String createJourney(String token, String vehicle) throws Exception {
        String body = """
                {"vehicleId": "%s", "originName": "Pune", "originLatitude": 18.5204, "originLongitude": 73.8567,
                 "destinationName": "Goa", "destinationLatitude": 15.2993, "destinationLongitude": 74.124,
                 "initialSocPct": 95}
                """.formatted(vehicle);
        return JsonPath.read(mvc.perform(postJson("/api/v1/journeys", token, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String body(String vehicle, String extra) {
        return "{\"vehicleId\": \"%s\", \"dataSource\": \"MANUAL\"%s}".formatted(vehicle, extra);
    }

    private ResultActions create(String token, String body) throws Exception {
        return mvc.perform(postJson(SESSIONS, token, body));
    }

    private static String sessionId(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void expectFieldError(String body, String field) throws Exception {
        create(ownerToken, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private static RequestBuilder postJson(String url, String token, String body) {
        return post(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static RequestBuilder patchJson(String url, String token, String body) {
        return patch(url).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
