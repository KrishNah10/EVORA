package com.evora.backend.api;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/**
 * Full-stack verification of {@code GET /api/v1/sync/changes}: cursor pagination, limit bounds,
 * durable tombstones across all 6 user-owned tables, full-resync triggers, and tenant isolation.
 */
class SyncChangesApiIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private VehicleBatterySpecRepository specs;

    private UUID specId;
    private UUID userA;
    private String tokenA;

    @BeforeEach
    void setUp() {
        specId = specs.save(TestFixtures.spec()).getId();
        userA = newUser();
        tokenA = bearer(userA);
    }

    @Test
    void streamsOrderedChangesAcrossAllSixUserTablesWithPaginationAndTombstones() throws Exception {
        // 1. User profile provisioning (seq 1) + vehicle (seq 2)
        String vehicleId = JsonPath.read(mvc.perform(post("/api/v1/vehicles")
                        .header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batterySpecId\": \"%s\", \"nickname\": \"Nexon\"}".formatted(specId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");

        // 2. Journey with target below reserve (seq 3)
        String journeyId = JsonPath.read(mvc.perform(post("/api/v1/journeys")
                        .header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"vehicleId": "%s", "originName": "BLR", "originLatitude": 12.97, "originLongitude": 77.59,
                                 "destinationName": "MYS", "destinationLatitude": 12.30, "destinationLongitude": 76.64,
                                 "initialSocPct": 85, "targetArrivalSocPct": 10}
                                """.formatted(vehicleId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetBelowReserveWarning").value(true))
                .andReturn().getResponse().getContentAsString(), "$.id");

        // 3. Route with waypoint schema v1 (seq 4)
        mvc.perform(post("/api/v1/journeys/" + journeyId + "/routes")
                        .header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"routeSource": "MANUAL", "totalDistanceKm": 145.0, "estimatedDurationMinutes": 180,
                                 "estimatedEnergyKwh": 21.5, "estimatedArrivalSocPct": 35.0, "predictedChargingStops": 1,
                                 "waypointsSummary": {"schemaVersion": 1, "waypoints": [
                                   {"sequence": 0, "type": "ORIGIN", "latitude": 12.97, "longitude": 77.59, "name": "BLR"},
                                   {"sequence": 1, "type": "CHARGING_STOP", "latitude": 12.6, "longitude": 77.1, "chargeDurationMinutes": 20},
                                   {"sequence": 2, "type": "DESTINATION", "latitude": 12.30, "longitude": 76.64, "name": "MYS"}
                                 ]}}"""))
                .andExpect(status().isCreated());

        // 4. Charging session (seq 5)
        String sessionId = JsonPath.read(mvc.perform(post("/api/v1/charging-sessions")
                        .header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\": \"%s\", \"journeyId\": \"%s\", \"dataSource\": \"MANUAL\"}"
                                .formatted(vehicleId, journeyId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");

        // 5. Battery consumption record (seq 6)
        Instant observedAt = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        mvc.perform(post("/api/v1/battery-records")
                        .header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"records": [{"vehicleId": "%s", "journeyId": "%s", "recordedAt": "%s",
                                 "dataSource": "MANUAL", "socPct": 82.0}]}
                                """.formatted(vehicleId, journeyId, observedAt)))
                .andExpect(status().isCreated());

        // 6. Soft-delete charging session -> durable tombstone (seq 7)
        mvc.perform(delete("/api/v1/charging-sessions/" + sessionId).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNoContent());

        // Another user's activity must never leak into userA's feed
        String tokenB = bearer(newUser());
        mvc.perform(post("/api/v1/vehicles")
                        .header(HttpHeaders.AUTHORIZATION, tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batterySpecId\": \"%s\", \"nickname\": \"Intruders\"}".formatted(specId)))
                .andExpect(status().isCreated());

        // Pull page 1 (cursor=0, limit=4) -> seq 1..4, hasMore=true
        mvc.perform(get("/api/v1/sync/changes?cursor=0&limit=4").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestedCursor").value(0))
                .andExpect(jsonPath("$.nextCursor").value(4))
                .andExpect(jsonPath("$.latestCursor").value(7))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.fullResyncRequired").value(false))
                .andExpect(jsonPath("$.changes", hasSize(4)))
                .andExpect(jsonPath("$.changes[0].entityType").value("USER_PROFILE"))
                .andExpect(jsonPath("$.changes[0].profile.id").value(userA.toString()))
                .andExpect(jsonPath("$.changes[1].entityType").value("VEHICLE"))
                .andExpect(jsonPath("$.changes[1].vehicle.nickname").value("Nexon"))
                .andExpect(jsonPath("$.changes[2].entityType").value("JOURNEY"))
                .andExpect(jsonPath("$.changes[2].journey.targetBelowReserveWarning").value(true))
                .andExpect(jsonPath("$.changes[3].entityType").value("JOURNEY_ROUTE"))
                .andExpect(jsonPath("$.changes[3].journeyRoute.waypointsSummary.schemaVersion").value(1));

        // Pull page 2 (cursor=4, limit=4) -> seq 5..7, hasMore=false, seq 7 is DELETE tombstone
        mvc.perform(get("/api/v1/sync/changes?cursor=4&limit=4").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextCursor").value(7))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.changes", hasSize(3)))
                .andExpect(jsonPath("$.changes[0].entityType").value("CHARGING_SESSION"))
                .andExpect(jsonPath("$.changes[1].entityType").value("BATTERY_RECORD"))
                .andExpect(jsonPath("$.changes[1].batteryRecord.socPct").value(82.0))
                .andExpect(jsonPath("$.changes[2].entityType").value("CHARGING_SESSION"))
                .andExpect(jsonPath("$.changes[2].operation").value("DELETE"))
                .andExpect(jsonPath("$.changes[2].deleted").value(true))
                .andExpect(jsonPath("$.changes[2].chargingSession").value(nullValue()));

        // Pull at tip -> empty page
        mvc.perform(get("/api/v1/sync/changes?cursor=7&limit=100").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextCursor").value(7))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.changes", hasSize(0)));
    }

    @Test
    void validatesBoundsAndSignalsFullResyncWhenCursorPredatesHistoryOrExceedsServerState() throws Exception {
        // Invalid parameters -> 400
        mvc.perform(get("/api/v1/sync/changes?cursor=-1&limit=10").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("cursor"));
        mvc.perform(get("/api/v1/sync/changes?cursor=0&limit=501").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("limit"));

        // Cursor ahead of server state -> fullResyncRequired=true
        mvc.perform(get("/api/v1/sync/changes?cursor=99&limit=10").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullResyncRequired").value(true))
                .andExpect(jsonPath("$.fullResyncReason").value("CURSOR_AHEAD_OF_SERVER"))
                .andExpect(jsonPath("$.nextCursor").value(0))
                .andExpect(jsonPath("$.latestCursor").value(1))
                .andExpect(jsonPath("$.changes", hasSize(0)));

        // Advance user cursor to 2 and raise compacted retention floor to 3 -> cursor 1 triggers HISTORY_COMPACTED
        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"displayName\": \"Compacted\"}"))
                .andExpect(status().isOk());
        DATABASE.jdbc().update(
                "UPDATE evora.user_sync_state SET min_available_change_seq = 3 WHERE user_id = ?", userA);

        mvc.perform(get("/api/v1/sync/changes?cursor=1&limit=10").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullResyncRequired").value(true))
                .andExpect(jsonPath("$.fullResyncReason").value("HISTORY_COMPACTED"))
                .andExpect(jsonPath("$.nextCursor").value(0))
                .andExpect(jsonPath("$.minAvailableCursor").value(3));
    }

    @Test
    void repeatedUpdatesFollowedBySoftDeleteConvergeCleanlyAcrossPagination() throws Exception {
        UUID vehicleId = UUID.randomUUID();
        mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\": \"%s\", \"batterySpecId\": \"%s\", \"nickname\": \"V1\"}"
                                .formatted(vehicleId, specId)))
                .andExpect(status().isCreated());

        mvc.perform(patch("/api/v1/vehicles/" + vehicleId).header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"nickname\": \"V2\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/vehicles/" + vehicleId).header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 2, \"nickname\": \"V3\"}"))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/vehicles/" + vehicleId).param("expectedSyncVersion", "3")
                        .header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isNoContent());

        // Page 1 (limit 2): profile seq 1 + vehicle create seq 2
        mvc.perform(get("/api/v1/sync/changes?cursor=0&limit=2").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextCursor").value(2))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.changes", hasSize(2)))
                .andExpect(jsonPath("$.changes[1].entityType").value("VEHICLE"))
                .andExpect(jsonPath("$.changes[1].operation").value("UPSERT"));

        // Page 2 (limit 3 from cursor 2): two updates (seq 3, 4) + trailing DELETE tombstone (seq 5)
        mvc.perform(get("/api/v1/sync/changes?cursor=2&limit=3").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextCursor").value(5))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.changes", hasSize(3)))
                .andExpect(jsonPath("$.changes[0].syncVersion").value(2))
                .andExpect(jsonPath("$.changes[1].syncVersion").value(3))
                .andExpect(jsonPath("$.changes[2].operation").value("DELETE"))
                .andExpect(jsonPath("$.changes[2].deleted").value(true))
                .andExpect(jsonPath("$.changes[2].syncVersion").value(4))
                .andExpect(jsonPath("$.changes[2].vehicle").value(nullValue()));
    }
}
