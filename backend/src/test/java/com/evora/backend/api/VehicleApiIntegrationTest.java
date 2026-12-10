package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** {@code /api/v1/vehicles}: ownership isolation, defaults, validation and soft delete. */
class VehicleApiIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private VehicleBatterySpecRepository specs;

    private UUID owner;
    private String ownerToken;
    private UUID specId;

    @BeforeEach
    void setUp() {
        owner = newUser();
        ownerToken = bearer(owner);
        specId = specs.save(TestFixtures.spec()).getId();
    }

    @Test
    void createListGetLifecycle() throws Exception {
        String id = createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "  Daily EV ", "registrationNumber": "kl07ab1234"}
                """.formatted(specId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nickname").value("Daily EV"))
                .andExpect(jsonPath("$.registrationNumber").value("KL07AB1234"))
                .andExpect(jsonPath("$.defaultVehicle").value(true))
                .andExpect(jsonPath("$.telemetryCapability").value("NONE"))
                .andExpect(jsonPath("$.minReserveSocPct").value(15.0))
                .andExpect(jsonPath("$.targetChargeSocPct").value(80.0))
                .andExpect(jsonPath("$.vehicleStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.syncVersion").value(1))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("/api/v1/vehicles/", "");

        mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batterySpecId").value(specId.toString()));
    }

    @Test
    void clientGeneratedIdReplaysIdenticalNormalizedPayloadConflictsOnMismatchOrOtherUserAndGoes410WhenDeleted()
            throws Exception {
        UUID clientId = UUID.randomUUID();
        String body = ("{\"id\": \"%s\", \"batterySpecId\": \"%s\", \"nickname\": \"  Offline  \", "
                + "\"registrationNumber\": \"kl07ab1234\", \"minReserveSocPct\": 15}")
                .formatted(clientId, specId);
        createVehicle(ownerToken, body)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/vehicles/" + clientId))
                .andExpect(header().doesNotExist("Idempotent-Replay"))
                .andExpect(jsonPath("$.id").value(clientId.toString()));

        // Normalized equivalent retry -> 200 OK + Idempotent-Replay: true
        String normalizedRetry = ("{\"id\": \"%s\", \"batterySpecId\": \"%s\", \"nickname\": \"Offline\", "
                + "\"registrationNumber\": \" KL07AB1234 \", \"minReserveSocPct\": 15.00}")
                .formatted(clientId, specId);
        createVehicle(ownerToken, normalizedRetry)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(clientId.toString()))
                .andExpect(jsonPath("$.syncVersion").value(1));

        // Same user + same id + different payload -> 409 Conflict
        String differentBody = "{\"id\": \"%s\", \"batterySpecId\": \"%s\", \"nickname\": \"Modified\"}"
                .formatted(clientId, specId);
        createVehicle(ownerToken, differentBody)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // Different user + same id -> generic 409 without cross-tenant disclosure
        createVehicle(bearer(newUser()), body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The request conflicts with existing data."));

        // Soft delete then retry same id -> 410 Gone
        mvc.perform(delete("/api/v1/vehicles/" + clientId).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        createVehicle(ownerToken, body)
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.status").value(410));
    }

    @Test
    void ownerComesFromTokenNeverFromBody() throws Exception {
        UUID victim = newUser();
        String id = idOf(createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "Mine", "userId": "%s"}
                """.formatted(specId, victim)).andExpect(status().isCreated()));
        assertThat(DATABASE.jdbc().queryForObject(
                "SELECT user_id FROM evora.vehicles WHERE id = ?::uuid", UUID.class, id)).isEqualTo(owner);
    }

    @Test
    void otherUsersCannotReadChangeOrDeleteAVehicle() throws Exception {
        String id = idOf(createVehicle(ownerToken, minimal("Private")));
        String intruder = bearer(newUser());

        mvc.perform(get("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, intruder))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, intruder)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"nickname\": \"Stolen\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/vehicles/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, intruder))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, intruder))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(get("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Private"));
    }

    @Test
    void exactlyOneDefaultVehicleIsMaintained() throws Exception {
        String first = idOf(createVehicle(ownerToken, minimal("First")));
        String second = idOf(createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "Second", "defaultVehicle": true}
                """.formatted(specId)));
        String third = idOf(createVehicle(ownerToken, minimal("Third")));
        assertDefaults(Map.of(first, false, second, true, third, false));

        // Clearing default bumped "first" to syncVersion 2; sending expectedSyncVersion=1 yields 409 with record.
        mvc.perform(patch("/api/v1/vehicles/" + first).header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"defaultVehicle\": true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentSyncVersion").value(2))
                .andExpect(jsonPath("$.record.id").value(first));

        mvc.perform(patch("/api/v1/vehicles/" + first).header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 2, \"defaultVehicle\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultVehicle").value(true))
                // 1 at creation, 2 when "second" took the default, 3 now
                .andExpect(jsonPath("$.syncVersion").value(3));
        assertDefaults(Map.of(first, true, second, false, third, false));
    }

    @Test
    void patchUpdatesFieldsAndEmptyStringClears() throws Exception {
        String id = idOf(createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "Car", "registrationNumber": "KL01A1",
                 "telemetryCapability": "OBD_BLE", "telemetryProvider": "Generic ELM327"}
                """.formatted(specId)));
        mvc.perform(patch("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"expectedSyncVersion": 1, "registrationNumber": "",
                                 "telemetryCapability": "NONE", "telemetryProvider": "",
                                 "minReserveSocPct": 20.5, "targetChargeSocPct": 90, "vehicleStatus": "ARCHIVED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Car"))
                .andExpect(jsonPath("$.registrationNumber").doesNotExist())
                .andExpect(jsonPath("$.telemetryCapability").value("NONE"))
                .andExpect(jsonPath("$.telemetryProvider").doesNotExist())
                .andExpect(jsonPath("$.minReserveSocPct").value(20.5))
                .andExpect(jsonPath("$.targetChargeSocPct").value(90.0))
                .andExpect(jsonPath("$.vehicleStatus").value("ARCHIVED"));
    }

    @Test
    void invalidRequestsAreRejectedWithFieldErrors() throws Exception {
        createVehicle(ownerToken, "{\"nickname\": \"\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("batterySpecId", "nickname")));
        createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "X", "minReserveSocPct": 60}
                """.formatted(specId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("minReserveSocPct"));
        createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "X", "vin": "MA1-<script>"}
                """.formatted(specId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("vin"));
        createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "X"}
                """.formatted(UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("batterySpecId"));
        createVehicle(ownerToken, """
                {"batterySpecId": "%s", "nickname": "X", "telemetryProvider": "Acme"}
                """.formatted(specId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("telemetryProvider"));
    }

    @Test
    void vinIsUniquePerOwnerWithoutDatabaseDetails() throws Exception {
        String vin = "MA1TEST" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"V\", \"vin\": \"%s\"}".formatted(specId, vin);
        createVehicle(ownerToken, body).andExpect(status().isCreated());
        createVehicle(ownerToken, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The request conflicts with existing data."));
    }

    /** V6: a VIN registered by another account must not be detectable (no 409 oracle across users). */
    @Test
    void anotherAccountsVinIsNeitherRevealedNorBlocking() throws Exception {
        String vin = "MA1PRIV" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"V\", \"vin\": \"%s\"}".formatted(specId, vin);
        createVehicle(ownerToken, body).andExpect(status().isCreated());
        String otherToken = bearer(newUser());
        createVehicle(otherToken, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vin").value(vin));
        String other = idOf(createVehicle(otherToken, minimal("Second")));
        mvc.perform(patch("/api/v1/vehicles/" + other).header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"vin\": \"%s\"}".formatted(vin)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteIsASoftDeleteTombstoneAndRequiresExpectedSyncVersion() throws Exception {
        String id = idOf(createVehicle(ownerToken, minimal("Old")));
        mvc.perform(delete("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expectedSyncVersion"));

        mvc.perform(patch("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"nickname\": \"Bumped\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.syncVersion").value(2));

        // Stale delete with expectedSyncVersion=1 -> 409 carrying current server record
        mvc.perform(delete("/api/v1/vehicles/" + id).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.resourceType").value("VEHICLE"))
                .andExpect(jsonPath("$.currentSyncVersion").value(2))
                .andExpect(jsonPath("$.record.nickname").value("Bumped"));

        mvc.perform(delete("/api/v1/vehicles/" + id).param("expectedSyncVersion", "2")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/vehicles/" + id).param("expectedSyncVersion", "2")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$", hasSize(0)));

        Map<String, Object> row = DATABASE.jdbc().queryForMap(
                "SELECT deleted_at, is_default, sync_version FROM evora.vehicles WHERE id = ?::uuid", id);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("is_default")).isEqualTo(false);
        assertThat(row.get("sync_version")).isEqualTo(3L);

        // The next vehicle becomes the default again.
        createVehicle(ownerToken, minimal("New")).andExpect(jsonPath("$.defaultVehicle").value(true));
    }

    @Test
    void batterySpecCatalogIsReadOnlyAndListsVerifiedEntries() throws Exception {
        VehicleBatterySpec verified = TestFixtures.spec();
        verified.setVerifiedCatalog(true);
        UUID verifiedId = specs.save(verified).getId();

        mvc.perform(get("/api/v1/battery-specs").param("category", "FOUR_WHEELER")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '%s')]".formatted(verifiedId)).exists())
                .andExpect(jsonPath("$[?(@.id == '%s')]".formatted(specId)).isEmpty());
        mvc.perform(get("/api/v1/battery-specs").param("category", "TWO_WHEELER")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$[?(@.id == '%s')]".formatted(verifiedId)).isEmpty());
        mvc.perform(get("/api/v1/battery-specs/" + verifiedId).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primaryConnectorType").value("CCS2"));
        mvc.perform(get("/api/v1/battery-specs/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/battery-specs").header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void concurrentDuplicateClientIdCreatesSerializeCleanly() throws Exception {
        UUID clientId = UUID.randomUUID();
        String body = "{\"id\": \"%s\", \"batterySpecId\": \"%s\", \"nickname\": \"RaceEV\"}".formatted(clientId, specId);
        // Ensure user profile exists before parallel calls race on client ID create.
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, ownerToken)).andExpect(status().isOk());

        var ready = new java.util.concurrent.CountDownLatch(2);
        var go = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var f1 = pool.submit(() -> {
                ready.countDown();
                go.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return createVehicle(ownerToken, body).andReturn().getResponse().getStatus();
            });
            var f2 = pool.submit(() -> {
                ready.countDown();
                go.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return createVehicle(ownerToken, body).andReturn().getResponse().getStatus();
            });
            assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(List.of(
                    f1.get(5, java.util.concurrent.TimeUnit.SECONDS),
                    f2.get(5, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 200);
        }
        assertThat(DATABASE.jdbc().queryForObject(
                "SELECT count(*) FROM evora.vehicles WHERE id = ?", Long.class, clientId)).isEqualTo(1L);
    }

    @Test
    void archivingClearsTheDefaultAndAnArchivedVehicleCannotBecomeTheDefault() throws Exception {
        String first = idOf(createVehicle(ownerToken, minimal("First")));
        String second = idOf(createVehicle(ownerToken, minimal("Second")));
        assertDefaults(Map.of(first, true, second, false));

        // Archiving the default clears its flag; no other vehicle is promoted automatically.
        patchVehicle(first, "{\"expectedSyncVersion\": 1, \"vehicleStatus\": \"ARCHIVED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleStatus").value("ARCHIVED"))
                .andExpect(jsonPath("$.defaultVehicle").value(false))
                .andExpect(jsonPath("$.syncVersion").value(2));
        assertDefaults(Map.of(first, false, second, false));

        // An archived vehicle cannot be made the default...
        patchVehicle(first, "{\"expectedSyncVersion\": 2, \"defaultVehicle\": true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("defaultVehicle"));
        // ...nor archived and made the default in one request; the rejected request changes nothing.
        patchVehicle(second, "{\"expectedSyncVersion\": 1, \"vehicleStatus\": \"ARCHIVED\", \"defaultVehicle\": true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("defaultVehicle"));
        mvc.perform(get("/api/v1/vehicles/" + second).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$.vehicleStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.syncVersion").value(1));

        // Restoring the vehicle does not make it the default; it can then be chosen explicitly.
        patchVehicle(first, "{\"expectedSyncVersion\": 2, \"vehicleStatus\": \"ACTIVE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.defaultVehicle").value(false));
        patchVehicle(first, "{\"expectedSyncVersion\": 3, \"defaultVehicle\": true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultVehicle").value(true));
        assertDefaults(Map.of(first, true, second, false));
    }

    @Test
    void listCanBeFilteredByStatusAndStaysScopedToTheOwner() throws Exception {
        String active = idOf(createVehicle(ownerToken, minimal("Daily")));
        String archived = idOf(createVehicle(ownerToken, minimal("Old")));
        patchVehicle(archived, "{\"expectedSyncVersion\": 1, \"vehicleStatus\": \"ARCHIVED\"}")
                .andExpect(status().isOk());
        String deleted = idOf(createVehicle(ownerToken, minimal("Gone")));
        mvc.perform(delete("/api/v1/vehicles/" + deleted).param("expectedSyncVersion", "1")
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        // Another account's archived vehicle must never show up in the owner's lists.
        String other = bearer(newUser());
        String foreign = idOf(createVehicle(other, minimal("Foreign")));
        mvc.perform(patch("/api/v1/vehicles/" + foreign).header(HttpHeaders.AUTHORIZATION, other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"vehicleStatus\": \"ARCHIVED\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(active, archived)));
        mvc.perform(get("/api/v1/vehicles").param("status", "ACTIVE").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(active)));
        mvc.perform(get("/api/v1/vehicles").param("status", "ARCHIVED").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(archived)));
        mvc.perform(get("/api/v1/vehicles").param("status", "SCRAPPED").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
    }

    private ResultActions patchVehicle(String id, String body) throws Exception {
        return mvc.perform(patch("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String minimal(String nickname) {
        return "{\"batterySpecId\": \"%s\", \"nickname\": \"%s\"}".formatted(specId, nickname);
    }

    private ResultActions createVehicle(String token, String body) throws Exception {
        return mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void assertDefaults(Map<String, Boolean> expected) throws Exception {
        String list = mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andReturn().getResponse().getContentAsString();
        expected.forEach((id, isDefault) -> assertThat(
                JsonPath.<java.util.List<Boolean>>read(list, "$[?(@.id == '" + id + "')].defaultVehicle"))
                .as("default flag of %s", id).containsExactly(isDefault));
    }
}
