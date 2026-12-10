package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Phase 5 M5 session rules: one session in progress per vehicle, charging never lowers the state of charge, and a
 * read-only summary whose totals say how many sessions reported each value and where the values came from.
 */
class ChargingSessionLifecycleApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String SESSIONS = "/api/v1/charging-sessions";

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
    void aVehicleChargesInOnlyOneSessionAtATime() throws Exception {
        UUID firstId = UUID.randomUUID();
        String firstBody = body(vehicleId, "MANUAL", ", \"id\": \"%s\", \"sessionStatus\": \"IN_PROGRESS\"".formatted(firstId));
        create(ownerToken, firstBody).andExpect(status().isCreated());

        create(ownerToken, body(vehicleId, "MANUAL", ", \"sessionStatus\": \"IN_PROGRESS\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://evora.app/problems/active-session-conflict"))
                .andExpect(jsonPath("$.title").value("Charging session already in progress"))
                .andExpect(jsonPath("$.activeSessionId").value(firstId.toString()));

        // Retrying the first create is still a replay, not a conflict with itself.
        create(ownerToken, firstBody)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"));
        // Another vehicle can charge at the same time; planned and logged sessions are not affected.
        create(ownerToken, body(createVehicle(ownerToken), "MANUAL", ", \"sessionStatus\": \"IN_PROGRESS\""))
                .andExpect(status().isCreated());
        create(ownerToken, body(vehicleId, "MANUAL", "")).andExpect(status().isCreated());

        // Starting a planned session while another is in progress is refused the same way.
        String planned = sessionId(create(ownerToken, body(vehicleId, "MANUAL", "")));
        mvc.perform(patchJson(SESSIONS + "/" + planned, "{\"expectedSyncVersion\": 1, \"sessionStatus\": \"IN_PROGRESS\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.activeSessionId").value(firstId.toString()));

        // Once the first session completes, the next one can start.
        mvc.perform(patchJson(SESSIONS + "/" + firstId, "{\"expectedSyncVersion\": 1, \"sessionStatus\": \"COMPLETED\"}"))
                .andExpect(status().isOk());
        mvc.perform(patchJson(SESSIONS + "/" + planned, "{\"expectedSyncVersion\": 1, \"sessionStatus\": \"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void concurrentStartsOnOneVehicleLeaveExactlyOneSessionInProgress() throws Exception {
        int racers = 4;
        var ready = new CountDownLatch(racers);
        var go = new CountDownLatch(1);
        List<Integer> statuses;
        try (var pool = Executors.newFixedThreadPool(racers)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < racers; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    return create(ownerToken, body(vehicleId, "TELEMETRY", ", \"sessionStatus\": \"IN_PROGRESS\""))
                            .andReturn().getResponse().getStatus();
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get(10, TimeUnit.SECONDS));
            }
        }
        assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409, 409);
        assertThat(DATABASE.jdbc().queryForObject(
                "SELECT count(*) FROM evora.charging_sessions WHERE vehicle_id = ?::uuid AND session_status = 'IN_PROGRESS'",
                Long.class, vehicleId)).isEqualTo(1L);
    }

    @Test
    void movingAnActiveSessionOntoABusyVehicleIsRefusedAndDeletedSessionsDoNotBlock() throws Exception {
        String other = createVehicle(ownerToken);
        String busy = sessionId(create(ownerToken, body(other, "MANUAL", ", \"sessionStatus\": \"IN_PROGRESS\"")));
        String mine = sessionId(create(ownerToken, body(vehicleId, "MANUAL", ", \"sessionStatus\": \"IN_PROGRESS\"")));

        mvc.perform(patchJson(SESSIONS + "/" + mine, "{\"expectedSyncVersion\": 1, \"vehicleId\": \"%s\"}".formatted(other)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.activeSessionId").value(busy));

        mvc.perform(delete(SESSIONS + "/" + busy).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(patchJson(SESSIONS + "/" + mine, "{\"expectedSyncVersion\": 1, \"vehicleId\": \"%s\"}".formatted(other)))
                .andExpect(status().isOk());
    }

    @Test
    void chargingNeverLowersTheStateOfCharge() throws Exception {
        create(ownerToken, body(vehicleId, "MANUAL", ", \"startSocPct\": 60, \"endSocPct\": 40"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("endSocPct"));
        String id = sessionId(create(ownerToken, body(vehicleId, "MANUAL", ", \"startSocPct\": 60")));
        mvc.perform(patchJson(SESSIONS + "/" + id, "{\"expectedSyncVersion\": 1, \"endSocPct\": 59.99}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("endSocPct"));
        mvc.perform(patchJson(SESSIONS + "/" + id, "{\"expectedSyncVersion\": 1, \"endSocPct\": 60}"))
                .andExpect(status().isOk());
    }

    @Test
    void summaryTotalsCountOnlyCompletedSessionsAndSayWhereValuesCameFrom() throws Exception {
        String second = createVehicle(ownerToken);
        logged(vehicleId, "TELEMETRY", 2, ", \"energyDeliveredKwh\": 20, \"totalCostInr\": 400");
        logged(vehicleId, "MANUAL", 3, ", \"energyDeliveredKwh\": 10");
        logged(second, "CPO_RECEIPT", 4, ", \"energyDeliveredKwh\": 5, \"totalCostInr\": 110");
        logged(vehicleId, "TELEMETRY", 40, ", \"energyDeliveredKwh\": 99, \"totalCostInr\": 999"); // outside 30 days
        create(ownerToken, body(second, "ESTIMATED", ", \"sessionStatus\": \"IN_PROGRESS\", \"energyDeliveredKwh\": 3"))
                .andExpect(status().isCreated());
        create(ownerToken, body(vehicleId, "MANUAL", "")).andExpect(status().isCreated()); // PLANNED: no start time

        summary("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleId").doesNotExist())
                .andExpect(jsonPath("$.sessionsByStatus.COMPLETED").value(3))
                .andExpect(jsonPath("$.sessionsByStatus.IN_PROGRESS").value(1))
                .andExpect(jsonPath("$.sessionsByStatus.PLANNED").value(0))
                .andExpect(jsonPath("$.sessionsByStatus.ABORTED").value(0))
                .andExpect(jsonPath("$.completed.sessions").value(3))
                .andExpect(jsonPath("$.completed.sessionsBySource.TELEMETRY").value(1))
                .andExpect(jsonPath("$.completed.sessionsBySource.MANUAL").value(1))
                .andExpect(jsonPath("$.completed.sessionsBySource.CPO_RECEIPT").value(1))
                .andExpect(jsonPath("$.completed.sessionsBySource.ESTIMATED").value(0))
                .andExpect(jsonPath("$.completed.energyDeliveredKwh").value(35))
                .andExpect(jsonPath("$.completed.sessionsWithEnergy").value(3))
                .andExpect(jsonPath("$.completed.energyProvenance").value("USER_ENTERED"))
                .andExpect(jsonPath("$.completed.totalCostInr").value(510))
                .andExpect(jsonPath("$.completed.sessionsWithCost").value(2))
                .andExpect(jsonPath("$.completed.costProvenance").value("MEASURED"))
                .andExpect(jsonPath("$.completed.averageCostPerKwhInr").value(20.4))
                .andExpect(jsonPath("$.completed.sessionsWithEnergyAndCost").value(2));

        summary("?vehicleId=" + vehicleId)
                .andExpect(jsonPath("$.vehicleId").value(vehicleId))
                .andExpect(jsonPath("$.completed.sessions").value(2))
                .andExpect(jsonPath("$.completed.energyDeliveredKwh").value(30))
                .andExpect(jsonPath("$.completed.averageCostPerKwhInr").value(20))
                .andExpect(jsonPath("$.sessionsByStatus.IN_PROGRESS").value(0));
        summary("?from=" + now.minus(45, ChronoUnit.DAYS))
                .andExpect(jsonPath("$.completed.sessions").value(4));
    }

    @Test
    void anEmptySummaryHasZerosAndNoInventedProvenanceOrAverage() throws Exception {
        summary("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed.sessions").value(0))
                .andExpect(jsonPath("$.completed.energyDeliveredKwh").value(0))
                .andExpect(jsonPath("$.completed.energyProvenance").doesNotExist())
                .andExpect(jsonPath("$.completed.costProvenance").doesNotExist())
                .andExpect(jsonPath("$.completed.averageCostPerKwhInr").doesNotExist());
    }

    @Test
    void summaryIsOwnerScopedAndValidated() throws Exception {
        logged(vehicleId, "TELEMETRY", 1, ", \"energyDeliveredKwh\": 20");
        String otherToken = bearer(newUser());
        mvc.perform(get(SESSIONS + "/summary").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed.sessions").value(0));
        mvc.perform(get(SESSIONS + "/summary?vehicleId=" + vehicleId).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get(SESSIONS + "/summary")).andExpect(status().isUnauthorized());
        summary("?from=%s&to=%s".formatted(now, now.minus(1, ChronoUnit.DAYS)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("to"));
    }

    private void logged(String vehicle, String source, int daysAgo, String extra) throws Exception {
        Instant started = now.minus(daysAgo, ChronoUnit.DAYS);
        create(ownerToken, body(vehicle, source, ", \"sessionStatus\": \"COMPLETED\", \"startedAt\": \"%s\", \"endedAt\": \"%s\"%s"
                .formatted(started, started.plus(1, ChronoUnit.HOURS), extra)))
                .andExpect(status().isCreated());
    }

    private ResultActions summary(String query) throws Exception {
        return mvc.perform(get(SESSIONS + "/summary" + query).header(HttpHeaders.AUTHORIZATION, ownerToken));
    }

    private String createVehicle(String token) throws Exception {
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Charger EV\"}".formatted(specId);
        return JsonPath.read(mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String body(String vehicle, String source, String extra) {
        return "{\"vehicleId\": \"%s\", \"dataSource\": \"%s\"%s}".formatted(vehicle, source, extra);
    }

    private ResultActions create(String token, String body) throws Exception {
        return mvc.perform(post(SESSIONS).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String sessionId(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private RequestBuilder patchJson(String url, String body) {
        return patch(url).header(HttpHeaders.AUTHORIZATION, ownerToken).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
