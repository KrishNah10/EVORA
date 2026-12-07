package com.evora.backend.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Malformed input and unexpected failures: every error is a {@code application/problem+json} body with a fixed,
 * client-safe detail, never parser messages, exception text, SQL or stack traces.
 */
@Import(ApiErrorHandlingIntegrationTest.FailingEndpoint.class)
class ApiErrorHandlingIntegrationTest extends AbstractApiIntegrationTest {

    /** Stands in for internal details (SQL, hostnames, values) that must never reach a client. */
    private static final String INTERNAL_MARKER = "INTERNAL-DETAIL-MARKER-7f3a";

    @Autowired
    private VehicleBatterySpecRepository specs;

    private String token;
    private String vehicleId;

    @BeforeEach
    void setUp() throws Exception {
        token = bearer(newUser());
        String body = "{\"batterySpecId\": \"%s\", \"nickname\": \"Error EV\"}"
                .formatted(specs.save(TestFixtures.spec()).getId());
        vehicleId = JsonPath.read(postJson("/api/v1/vehicles", body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    void malformedJsonIsABadRequestWithoutParserDetails() throws Exception {
        expectCleanBadRequest(postJson("/api/v1/charging-sessions", "{\"vehicleId\": \"" + vehicleId + "\", "));
        expectCleanBadRequest(postJson("/api/v1/battery-records", "[not json"));
        expectCleanBadRequest(postJson("/api/v1/journeys", ""));
    }

    @Test
    void wronglyTypedValuesAreBadRequests() throws Exception {
        String session = "{\"vehicleId\": \"%s\", \"dataSource\": %s}";
        expectCleanBadRequest(postJson("/api/v1/charging-sessions", session.formatted(vehicleId, "\"SOLAR\"")));
        expectCleanBadRequest(postJson("/api/v1/charging-sessions", session.formatted("not-a-uuid", "\"MANUAL\"")));
        expectCleanBadRequest(postJson("/api/v1/charging-sessions",
                "{\"vehicleId\": \"%s\", \"dataSource\": \"MANUAL\", \"startedAt\": \"yesterday\"}".formatted(vehicleId)));
        expectCleanBadRequest(postJson("/api/v1/charging-sessions",
                "{\"vehicleId\": \"%s\", \"dataSource\": \"MANUAL\", \"startSocPct\": \"lots\"}".formatted(vehicleId)));
    }

    @Test
    void unsupportedMediaTypeAndMethodAreReportedAsSuch() throws Exception {
        mvc.perform(post("/api/v1/charging-sessions").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.TEXT_PLAIN).content("vehicleId=" + vehicleId))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mvc.perform(put("/api/v1/charging-sessions").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void unexpectedFailuresAreGeneric500sThatHideTheCause() throws Exception {
        mvc.perform(get(FailingController.PATH).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                .andExpect(content().string(not(containsString(INTERNAL_MARKER))))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    private ResultActions postJson(String url, String body) throws Exception {
        return mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectCleanBadRequest(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(content().string(not(containsString("jackson"))))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FailingEndpoint {

        @org.springframework.context.annotation.Bean
        FailingController failingController() {
            return new FailingController();
        }
    }

    /** Test-only endpoint whose failure message carries internal details. */
    @RestController
    static class FailingController {

        static final String PATH = "/api/v1/test-only/failure";

        @GetMapping(PATH)
        String fail() {
            throw new IllegalStateException("simulated failure: " + INTERNAL_MARKER);
        }
    }
}
