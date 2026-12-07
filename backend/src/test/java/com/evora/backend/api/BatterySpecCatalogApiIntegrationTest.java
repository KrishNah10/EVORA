package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.support.AbstractApiIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** {@code /api/v1/battery-specs} with the V7 Tata Motors / Mahindra catalogue: retrieval, variant selection, provenance. */
class BatterySpecCatalogApiIntegrationTest extends AbstractApiIntegrationTest {

    private String token;

    @BeforeEach
    void setUp() {
        token = bearer(newUser());
    }

    @Test
    void catalogListsEveryTataAndMahindraEntryWithSources() throws Exception {
        String tata = body(catalog("make", "Tata Motors"));
        String mahindra = body(catalog("make", "mahindra"));
        assertThat(JsonPath.<List<Object>>read(tata, "$")).hasSize(19);
        assertThat(JsonPath.<List<Object>>read(mahindra, "$")).hasSize(11);
        for (String list : List.of(tata, mahindra)) {
            assertThat(JsonPath.<List<Boolean>>read(list, "$[*].verifiedCatalog")).containsOnly(true);
            assertThat(JsonPath.<List<Object>>read(list, "$[?(@.sources.length() == 0)]")).isEmpty();
            assertThat(JsonPath.<List<String>>read(list, "$[*].sources[*].url")).allMatch(url -> url.startsWith("https://"));
            assertThat(JsonPath.<List<String>>read(list, "$[*].sources[*].verifiedOn")).containsOnly("2026-12-07");
            assertThat(JsonPath.<List<Object>>read(list, "$[*].usableCapacityKwh")).containsOnlyNulls();
            assertThat(JsonPath.<List<Object>>read(list, "$[*].nominalVoltageV")).containsOnlyNulls();
            assertThat(JsonPath.<List<Object>>read(list, "$[*].baselineEfficiencyWhPerKm")).containsOnlyNulls();
        }
    }

    @Test
    void eachBatteryVariantOfAModelIsASeparateEntryInLaunchAndCapacityOrder() throws Exception {
        catalog("make", "Tata Motors", "model", "nexon.ev")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].nominalCapacityKwh").value(org.hamcrest.Matchers.contains(30.0, 40.5, 45.0)))
                .andExpect(jsonPath("$[*].ratedRangeKm").value(org.hamcrest.Matchers.contains(325.0, 465.0, 489.0)))
                .andExpect(jsonPath("$[*].generation").value(everyItem(org.hamcrest.Matchers.is("All-new (2023)"))))
                .andExpect(jsonPath("$[2].rangeTestCycle").value("Urban + Extra Urban (certification body not stated)"));
        // The 2022 Nexon EV MAX shares 40.5 kWh but is a different generation with a different certified range.
        catalog("model", "Nexon EV MAX")
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ratedRangeKm").value(453.0))
                .andExpect(jsonPath("$[0].sources[*].evidenceNote", org.hamcrest.Matchers.hasItem(
                        org.hamcrest.Matchers.containsString("437 km"))));
    }

    @Test
    void generationsAndDriveLayoutsStaySeparate() throws Exception {
        String xuv = body(catalog("model", "XUV400"));
        assertThat(JsonPath.<List<String>>read(xuv, "$[*].generation"))
                .containsExactly("Launch (2023)", "Launch (2023)", "Pro (2024)", "Pro (2024)");
        // XUV400 Pro 34.5 kWh: 375 km (2024 press note) vs 359 km (product page) - disputed, so null.
        assertThat(JsonPath.<List<Object>>read(xuv, "$[?(@.generation == 'Pro (2024)' && @.nominalCapacityKwh == 34.5)].ratedRangeKm"))
                .containsExactly((Object) null);
        catalog("model", "Harrier.ev")
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].driveLayout").value(org.hamcrest.Matchers.contains("RWD", "AWD", "RWD")))
                .andExpect(jsonPath("$[0].ratedRangeKm").value(nullValue()))
                .andExpect(jsonPath("$[1].primaryConnectorType").value("CCS2"))
                .andExpect(jsonPath("$[2].primaryConnectorType").value(nullValue()));
    }

    @Test
    void mahindraInGloPacksAreLfpWithOnlyPublishedChargingValues() throws Exception {
        catalog("model", "BE 6")
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].batteryChemistry").value(everyItem(org.hamcrest.Matchers.is("LFP"))))
                .andExpect(jsonPath("$[*].maxAcChargeKw").value(everyItem(org.hamcrest.Matchers.is(11.0))))
                .andExpect(jsonPath("$[*].maxDcChargeKw").value(everyItem(nullValue())))
                .andExpect(jsonPath("$[0].ratedRangeKm").value(nullValue()))
                .andExpect(jsonPath("$[1].ratedRangeKm").value(682.0))
                .andExpect(jsonPath("$[1].rangeTestCycle").value("MIDC P1+P2"));
        catalog("model", "XEV 9S")
                .andExpect(jsonPath("$[*].nominalCapacityKwh").value(org.hamcrest.Matchers.contains(59.0, 70.0, 79.0)))
                .andExpect(jsonPath("$[*].primaryConnectorType").value(everyItem(org.hamcrest.Matchers.is("CCS2"))));
    }

    @Test
    void singleSpecIncludesSourcesAndUnknownSpecIs404() throws Exception {
        String id = JsonPath.read(body(catalog("model", "Punch.ev")), "$[1].id");
        mvc.perform(get("/api/v1/battery-specs/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variant").value("35 kWh (Long Range)"))
                .andExpect(jsonPath("$.sources", hasSize(3)))
                .andExpect(jsonPath("$.sources[*].publisher").value(everyItem(org.hamcrest.Matchers.is("Tata Motors"))))
                .andExpect(jsonPath("$.sources[0].fieldsCovered").isArray())
                .andExpect(jsonPath("$.sources[*].url").value(everyItem(startsWith("https://"))));
        mvc.perform(get("/api/v1/battery-specs/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/battery-specs/not-a-uuid").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        catalog("make", "x".repeat(101)).andExpect(status().isBadRequest());
        catalog("make", "No Such Make").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aVehicleCanBeLinkedToACatalogueVariant() throws Exception {
        String specId = JsonPath.read(body(catalog("model", "XEV 9S")), "$[1].id");
        mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batterySpecId\": \"%s\", \"nickname\": \"Seven seater\"}".formatted(specId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.batterySpecId").value(specId));
        mvc.perform(post("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batterySpecId\": \"%s\", \"nickname\": \"Ghost\"}".formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("batterySpecId"));
    }

    private ResultActions catalog(String... params) throws Exception {
        var request = get("/api/v1/battery-specs").header(HttpHeaders.AUTHORIZATION, token);
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
