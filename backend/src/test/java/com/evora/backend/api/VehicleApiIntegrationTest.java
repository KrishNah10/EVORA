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
    void clientGeneratedIdIsKeptAndReuseConflicts() throws Exception {
        UUID clientId = UUID.randomUUID();
        String body = "{\"id\": \"%s\", \"batterySpecId\": \"%s\", \"nickname\": \"Offline\"}".formatted(clientId, specId);
        createVehicle(ownerToken, body)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/vehicles/" + clientId))
                .andExpect(jsonPath("$.id").value(clientId.toString()));
        createVehicle(ownerToken, body).andExpect(status().isConflict());
        createVehicle(bearer(newUser()), body).andExpect(status().isConflict());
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
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\": \"Stolen\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, intruder))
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

        mvc.perform(patch("/api/v1/vehicles/" + first).header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"defaultVehicle\": true}"))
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
                                {"registrationNumber": "", "telemetryCapability": "NONE", "telemetryProvider": "",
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
                        .contentType(MediaType.APPLICATION_JSON).content("{\"vin\": \"%s\"}".formatted(vin)))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteIsASoftDeleteTombstone() throws Exception {
        String id = idOf(createVehicle(ownerToken, minimal("Old")));
        mvc.perform(delete("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/vehicles/" + id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(jsonPath("$", hasSize(0)));

        Map<String, Object> row = DATABASE.jdbc().queryForMap(
                "SELECT deleted_at, is_default, sync_version FROM evora.vehicles WHERE id = ?::uuid", id);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("is_default")).isEqualTo(false);
        assertThat(row.get("sync_version")).isEqualTo(2L);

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
