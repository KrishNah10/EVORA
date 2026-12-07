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
        UUID user = newAuthUser();
        String token = TestJwt.forUser(user).fullName("Asha Menon").email("asha@example.test").bearer();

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
        assertThat(DATABASE.superuserJdbc().queryForObject(
                "SELECT count(*) FROM evora.user_profiles WHERE id = ?", Long.class, user)).isEqualTo(1L);
    }

    @Test
    void displayNameFallsBackToEmailLocalPart() throws Exception {
        UUID user = newAuthUser();
        mvc.perform(get("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.forUser(user).email("ravi.k@example.test").bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("ravi.k"));
    }

    @Test
    void patchUpdatesPreferencesAndAdvancesSyncVersion() throws Exception {
        UUID user = newAuthUser();
        mvc.perform(patch("/api/v1/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName": "  Night Driver  ", "preferredDistanceUnit": "MI",
                                 "preferredCurrency": "USD", "timezone": "Europe/London",
                                 "id": "%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.toString()))
                .andExpect(jsonPath("$.displayName").value("Night Driver"))
                .andExpect(jsonPath("$.preferredDistanceUnit").value("MI"))
                .andExpect(jsonPath("$.preferredCurrency").value("USD"))
                .andExpect(jsonPath("$.timezone").value("Europe/London"))
                .andExpect(jsonPath("$.syncVersion").value(2));
    }

    @Test
    void patchRejectsInvalidValues() throws Exception {
        UUID user = newAuthUser();
        String token = bearer(user);
        expectFieldError(token, "{\"timezone\": \"Mars/Olympus\"}", "timezone");
        expectFieldError(token, "{\"preferredCurrency\": \"inr\"}", "preferredCurrency");
        expectFieldError(token, "{\"preferredCurrency\": \"ZZZ\"}", "preferredCurrency");
        expectFieldError(token, "{\"displayName\": \"   \"}", "displayName");

        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredDistanceUnit\": \"LIGHTYEAR\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tokenForUnknownAuthUserCannotCreateProfile() throws Exception {
        // auth.users has no such row: the P001 foreign key refuses the profile.
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The request conflicts with existing data."));
    }

    private void expectFieldError(String token, String body, String field) throws Exception {
        mvc.perform(patch("/api/v1/me").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }
}
