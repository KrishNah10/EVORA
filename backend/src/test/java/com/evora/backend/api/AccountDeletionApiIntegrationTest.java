package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * {@code DELETE /api/v1/me} (decision D2): immediate erasure of the caller's EVORA data, an accurate report of
 * what was and was not deleted, and refusal of every later request made with a token issued before the deletion.
 * The Keycloak half (the {@code delete_account} action) is exercised against a real Keycloak in the live
 * end-to-end run documented in {@code docs/ACCOUNT_DELETION.md}.
 */
class AccountDeletionApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String USER_TABLES = """
            SELECT (SELECT count(*) FROM evora.user_profiles WHERE id = ?)
                 + (SELECT count(*) FROM evora.vehicles WHERE user_id = ?)
                 + (SELECT count(*) FROM evora.journeys WHERE user_id = ?)
                 + (SELECT count(*) FROM evora.journey_routes r JOIN evora.journeys j ON j.id = r.journey_id WHERE j.user_id = ?)
                 + (SELECT count(*) FROM evora.charging_sessions WHERE user_id = ?)
                 + (SELECT count(*) FROM evora.battery_consumption_records WHERE user_id = ?)
            """;

    @Autowired
    private VehicleBatterySpecRepository specs;

    private final JdbcTemplate jdbc = DATABASE.jdbc();

    private UUID specId;
    private UUID stationId;

    @BeforeEach
    void setUp() {
        specId = specs.save(TestFixtures.spec()).getId();
        stationId = UUID.randomUUID();
        jdbc.update("INSERT INTO evora.charging_stations (id, name, latitude, longitude) VALUES (?, 'Shared station', 12.97, 77.59)",
                stationId);
    }

    @Test
    void deletesEveryUserOwnedRecordAndReportsBothSystemsTruthfully() throws Exception {
        UUID user = newUser();
        String token = bearer(user);
        UUID other = newUser();
        seedEverything(user);
        seedEverything(other);
        assertThat(userRows(user)).isEqualTo(7);

        deleteAccount(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evoraDataDeleted").value(true))
                .andExpect(jsonPath("$.identityAccountDeleted").value(false))
                .andExpect(jsonPath("$.identityAccountAction").value("delete_account"))
                .andExpect(jsonPath("$.deletedAt").isNotEmpty());

        assertThat(userRows(user)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.user_sync_state WHERE user_id = ?", Long.class, user))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.sync_change_log WHERE user_id = ?", Long.class, user))
                .isZero();
        assertThat(userRows(other)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.deleted_accounts WHERE subject_id = ?", Long.class, user))
                .isEqualTo(1);
        // Shared, non-personal data stays.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.charging_stations WHERE id = ?", Long.class, stationId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.vehicle_battery_specs WHERE id = ?", Long.class, specId))
                .isEqualTo(1);
    }

    @Test
    void deletionNeedsExplicitConfirmationAndAuthentication() throws Exception {
        UUID user = newUser();
        String token = bearer(user);
        seedEverything(user);
        mvc.perform(delete("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("confirm"));
        mvc.perform(delete("/api/v1/me").param("confirm", "false").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/me").param("confirm", "yes please").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/me").param("confirm", "true"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/me").param("confirm", "true").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        assertThat(userRows(user)).isEqualTo(7);
    }

    @Test
    void repeatingTheRequestIsHarmlessAndReportsTheOriginalDeletion() throws Exception {
        String token = bearer(newUser());
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
        String first = JsonPath.read(deleteAccount(token).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.deletedAt");
        deleteAccount(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").value(first))
                .andExpect(jsonPath("$.evoraDataDeleted").value(true));
    }

    @Test
    void aUserWhoNeverCreatedAProfileCanStillDeleteTheAccount() throws Exception {
        UUID user = newUser();
        deleteAccount(bearer(user)).andExpect(status().isOk()).andExpect(jsonPath("$.evoraDataDeleted").value(true));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.deleted_accounts WHERE subject_id = ?", Long.class, user))
                .isEqualTo(1);
        assertThat(userRows(user)).isZero();
    }

    @Test
    void aTokenIssuedBeforeTheDeletionCanNeitherReadNorRecreateAnything() throws Exception {
        UUID user = newUser();
        String token = bearer(user);
        seedEverything(user);
        deleteAccount(token).andExpect(status().isOk());

        expectAccountDeleted(mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)));
        expectAccountDeleted(mvc.perform(get("/api/v1/health").header(HttpHeaders.AUTHORIZATION, token)));
        expectAccountDeleted(mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"displayName\": \"Back again\"}")));
        expectAccountDeleted(mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)));
        expectAccountDeleted(mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"batterySpecId\": \"%s\", \"nickname\": \"Zombie\"}".formatted(specId))));
        expectAccountDeleted(mvc.perform(get("/api/v1/journeys").header(HttpHeaders.AUTHORIZATION, token)));
        expectAccountDeleted(mvc.perform(get("/api/v1/charging-sessions").header(HttpHeaders.AUTHORIZATION, token)));
        expectAccountDeleted(mvc.perform(get("/api/v1/sync/changes").header(HttpHeaders.AUTHORIZATION, token)));
        // Public shared catalogue endpoints ignore Authorization headers even from deleted accounts.
        mvc.perform(get("/api/v1/battery-specs").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/battery-specs/" + specId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/stations/" + stationId).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
        assertThat(userRows(user)).isZero();

        // A different (still active) account is unaffected.
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(newUser()))).andExpect(status().isOk());
    }

    @Test
    void aDatabaseFailureRollsBackTheWholeDeletion() throws Exception {
        UUID user = newUser();
        String token = bearer(user);
        seedEverything(user);
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String function = "public.it_block_profile_delete_" + suffix;
        jdbc.execute("CREATE FUNCTION " + function + "() RETURNS trigger LANGUAGE plpgsql AS "
                + "$$ BEGIN RAISE EXCEPTION 'simulated storage failure'; END $$");
        jdbc.execute("CREATE TRIGGER it_block_delete_" + suffix + " BEFORE DELETE ON evora.user_profiles FOR EACH ROW "
                + "WHEN (OLD.id = '" + user + "') EXECUTE FUNCTION " + function + "()");
        try {
            deleteAccount(token)
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                    .andExpect(content().string(org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString("simulated storage failure"))));
            assertThat(userRows(user)).isEqualTo(7);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM evora.deleted_accounts WHERE subject_id = ?", Long.class, user))
                    .isZero();
            mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
        } finally {
            jdbc.execute("DROP TRIGGER it_block_delete_" + suffix + " ON evora.user_profiles");
            jdbc.execute("DROP FUNCTION " + function + "()");
        }
        // Recovery: the same request succeeds once the failure is gone.
        deleteAccount(token).andExpect(status().isOk());
        assertThat(userRows(user)).isZero();
    }

    @Test
    void concurrentAccountDeletionAndWritesSerializeWithoutDeadlock() throws Exception {
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 5; round++) {
                UUID user = newUser();
                String token = bearer(user);
                seedEverything(user);
                var ready = new java.util.concurrent.CountDownLatch(2);
                var go = new java.util.concurrent.CountDownLatch(1);

                var deleteFuture = pool.submit(() -> {
                    ready.countDown();
                    go.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    return deleteAccount(token).andReturn().getResponse().getStatus();
                });
                var writeFuture = pool.submit(() -> {
                    ready.countDown();
                    go.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    return mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"batterySpecId\": \"%s\", \"nickname\": \"RaceCar\"}".formatted(specId)))
                            .andReturn().getResponse().getStatus();
                });

                assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                go.countDown();

                int deleteStatus = deleteFuture.get(10, java.util.concurrent.TimeUnit.SECONDS);
                int writeStatus = writeFuture.get(10, java.util.concurrent.TimeUnit.SECONDS);
                assertThat(deleteStatus).isEqualTo(200);
                // If write ran first (201), deletion cascaded it away; if deletion ran first, write hits guard (403) or fk conflict (409).
                assertThat(writeStatus).isIn(201, 403, 409);
                assertThat(userRows(user)).isZero();
                assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM evora.user_sync_state WHERE user_id = ?", Long.class, user)).isZero();
                assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM evora.sync_change_log WHERE user_id = ?", Long.class, user)).isZero();
                assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM evora.deleted_accounts WHERE subject_id = ?", Long.class, user))
                        .isEqualTo(1);
                expectAccountDeleted(mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batterySpecId\": \"%s\", \"nickname\": \"AfterWipe\"}".formatted(specId))));
            }
        }
    }

    private ResultActions deleteAccount(String token) throws Exception {
        return mvc.perform(delete("/api/v1/me").param("confirm", "true").header(HttpHeaders.AUTHORIZATION, token));
    }

    private static void expectAccountDeleted(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Account deleted"));
    }

    /** Profile, vehicle, journey, route, charging session (at a shared station) and two battery readings: 7 rows. */
    private void seedEverything(UUID user) throws Exception {
        String vehicle = JsonPath.read(mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batterySpecId\": \"%s\", \"nickname\": \"Daily\", \"vin\": \"MA1DEL%s\"}"
                                .formatted(specId, user.toString().replace("-", "").substring(0, 11).toUpperCase())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        UUID vehicleId = UUID.fromString(vehicle);
        UUID journey = UUID.randomUUID();
        UUID route = UUID.randomUUID();
        jdbc.update("INSERT INTO evora.journeys (id, user_id, vehicle_id, origin_name, origin_latitude, origin_longitude, "
                + "destination_name, destination_latitude, destination_longitude, initial_soc_pct, initial_soc_source, "
                + "target_arrival_soc_pct) VALUES (?, ?, ?, 'A', 12.9, 77.5, 'B', 13.0, 77.6, 80, 'MANUAL', 20)",
                journey, user, vehicleId);
        jdbc.update("INSERT INTO evora.journey_routes (id, journey_id, route_source, total_distance_km, estimated_duration_minutes, "
                + "estimated_energy_kwh, estimated_arrival_soc_pct) VALUES (?, ?, 'MANUAL', 42, 55, 6.5, 60)", route, journey);
        jdbc.update("INSERT INTO evora.charging_sessions (id, user_id, vehicle_id, journey_id, station_id, data_source) "
                + "VALUES (?, ?, ?, ?, ?, 'MANUAL')", UUID.randomUUID(), user, vehicleId, journey, stationId);
        jdbc.update("INSERT INTO evora.battery_consumption_records (id, user_id, vehicle_id, journey_id, journey_route_id, "
                + "recorded_at, data_source, soc_pct) VALUES (?, ?, ?, ?, ?, now(), 'MANUAL', 70)",
                UUID.randomUUID(), user, vehicleId, journey, route);
        jdbc.update("INSERT INTO evora.battery_consumption_records (id, user_id, vehicle_id, recorded_at, data_source, soc_pct) "
                + "VALUES (?, ?, ?, now() - interval '1 hour', 'MANUAL', 71)", UUID.randomUUID(), user, vehicleId);
    }

    private long userRows(UUID user) {
        return jdbc.queryForObject(USER_TABLES, Long.class, user, user, user, user, user, user);
    }
}
