package com.evora.backend.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestJwt;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** {@code /api/v1/me}: lazy provisioning and preference updates. */
class ProfileApiIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void firstRequestProvisionsProfileFromTokenMetadata() throws Exception {
        UUID user = newUser();
        String token = TestJwt.forUser(user).name("Asha Menon").email("asha@example.test").bearer();

        String first = mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.toString()))
                .andExpect(jsonPath("$.displayName").value("Asha Menon"))
                .andExpect(jsonPath("$.preferredDistanceUnit").value("KM"))
                .andExpect(jsonPath("$.preferredCurrency").value("INR"))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.syncVersion").value(1))
                .andReturn().getResponse().getContentAsString();

        String second = mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(second).isEqualTo(first);
        assertThat(DATABASE.jdbc().queryForObject(
                "SELECT count(*) FROM evora.user_profiles WHERE id = ?", Long.class, user)).isEqualTo(1L);
    }

    @Test
    void displayNameFallsBackToEmailLocalPart() throws Exception {
        UUID user = newUser();
        mvc.perform(get("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.forUser(user).email("ravi.k@example.test").bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("ravi.k"));
    }

    @Test
    void patchUpdatesPreferencesAndAdvancesSyncVersionAndEnforcesOcc() throws Exception {
        UUID user = newUser();
        String token = bearer(user);
        mvc.perform(patch("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"expectedSyncVersion": 1, "displayName": "  Night Driver  ",
                                 "preferredDistanceUnit": "MI", "preferredCurrency": "USD",
                                 "timezone": "Europe/London", "id": "%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.toString()))
                .andExpect(jsonPath("$.displayName").value("Night Driver"))
                .andExpect(jsonPath("$.preferredDistanceUnit").value("MI"))
                .andExpect(jsonPath("$.preferredCurrency").value("USD"))
                .andExpect(jsonPath("$.timezone").value("Europe/London"))
                .andExpect(jsonPath("$.syncVersion").value(2));

        // Missing expectedSyncVersion -> 400
        expectFieldError(token, "{\"displayName\": \"Oops\"}", "expectedSyncVersion");

        // Stale expectedSyncVersion -> 409 ProblemDetail with server record
        mvc.perform(patch("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedSyncVersion\": 1, \"displayName\": \"Stale\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.resourceType").value("USER_PROFILE"))
                .andExpect(jsonPath("$.expectedSyncVersion").value(1))
                .andExpect(jsonPath("$.currentSyncVersion").value(2))
                .andExpect(jsonPath("$.record.displayName").value("Night Driver"));
    }

    @Test
    void patchRejectsInvalidValues() throws Exception {
        UUID user = newUser();
        String token = bearer(user);
        expectFieldError(token, "{\"expectedSyncVersion\": 1, \"timezone\": \"Mars/Olympus\"}", "timezone");
        expectFieldError(token, "{\"expectedSyncVersion\": 1, \"preferredCurrency\": \"inr\"}", "preferredCurrency");
        expectFieldError(token, "{\"expectedSyncVersion\": 1, \"preferredCurrency\": \"ZZZ\"}", "preferredCurrency");
        expectFieldError(token, "{\"expectedSyncVersion\": 1, \"displayName\": \"   \"}", "displayName");

        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredDistanceUnit\": \"LIGHTYEAR\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    private void expectFieldError(String token, String body, String field) throws Exception {
        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }
}
