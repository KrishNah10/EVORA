package com.evora.backend.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import com.evora.backend.support.TestJwt;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Authentication, response hardening and public surface of the API. */
class ApiSecurityIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private VehicleBatterySpecRepository specs;

    @Autowired
    private ChargingStationRepository stations;

    @Test
    void healthProbesAllowAnonymousGetWithoutTokenAndRejectInvalidTokensAndOperationalRoutes() throws Exception {
        String expired = "Bearer " + TestJwt.forUser(UUID.randomUUID())
                .expiresAt(Instant.now().minusSeconds(120)).sign();

        mvc.perform(get("/api/v1/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());

        // /api/v1/health and /actuator/health reject invalid or expired bearer tokens.
        mvc.perform(get("/api/v1/health").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/health").header(HttpHeaders.AUTHORIZATION, expired))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health").header(HttpHeaders.AUTHORIZATION, expired))
                .andExpect(status().isUnauthorized());

        // Operational /actuator sub-routes, /actuator/info, and /v3/api-docs are not anonymous.
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isUnauthorized());
    }

    @Test
    void exactFourPublicCatalogEndpointsIgnoreMissingExpiredOrMalformedBearerTokens() throws Exception {
        VehicleBatterySpec spec = TestFixtures.spec();
        spec.setVerifiedCatalog(true);
        UUID specId = specs.saveAndFlush(spec).getId();
        ChargingStation station = stations.saveAndFlush(TestFixtures.station());

        String expired = "Bearer " + TestJwt.forUser(UUID.randomUUID())
                .expiresAt(Instant.now().minusSeconds(120)).sign();
        for (String path : new String[] {
                "/api/v1/battery-specs",
                "/api/v1/battery-specs/" + specId,
                "/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71",
                "/api/v1/stations/" + station.getId()}) {
            mvc.perform(get(path)).andExpect(status().isOk());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                    .andExpect(status().isOk());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, expired))
                    .andExpect(status().isOk());
        }
        // Nested multi-segment paths beyond {specId}/{stationId} do not match the anonymous catalogue chain.
        mvc.perform(get("/api/v1/battery-specs/" + specId + "/extra")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/stations/" + station.getId() + "/extra")).andExpect(status().isUnauthorized());

        // Non-GET requests remain protected.
        mvc.perform(post("/api/v1/battery-specs").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/stations").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiRequiresBearerToken() throws Exception {
        for (String path : new String[] {"/api/v1/me", "/api/v1/vehicles",
                "/api/v1/journeys", "/api/v1/charging-sessions",
                "/api/v1/sync/changes?cursor=0&limit=50",
                "/api/v1/battery-records/latest?vehicleId=" + UUID.randomUUID()}) {
            mvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
        }
    }

    static Stream<Arguments> rejectedTokens() {
        UUID user = UUID.randomUUID();
        return Stream.of(
                Arguments.of("expired", TestJwt.forUser(user).expiresAt(Instant.now().minusSeconds(120)).sign()),
                Arguments.of("wrong issuer", TestJwt.forUser(user).issuer("https://attacker.example/realms/evora").sign()),
                Arguments.of("other realm", TestJwt.forUser(user).issuer(TestJwt.ISSUER.replace("/evora", "/master")).sign()),
                Arguments.of("Keycloak default audience only", TestJwt.forUser(user).audience("account").sign()),
                Arguments.of("ID token (aud = client id)", TestJwt.forUser(user).audience("evora-mobile").claim("typ", "ID").sign()),
                Arguments.of("missing audience", TestJwt.forUser(user).audience(null).sign()),
                Arguments.of("non-UUID subject", TestJwt.forUser(user).subject("admin").sign()),
                Arguments.of("missing subject", TestJwt.forUser(user).subject(null).sign()),
                Arguments.of("foreign signing key", TestJwt.forUser(user).signedWithForeignKey().sign()),
                Arguments.of("unsigned (alg none)", unsigned(user)),
                Arguments.of("garbage", "not.a.jwt"));
    }

    private static String unsigned(UUID user) {
        String signed = TestJwt.forUser(user).sign();
        String payload = signed.split("\\.")[1];
        String header = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return header + "." + payload + ".";
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedTokens")
    void invalidTokensAreRejected(String description, String token) throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenIsAcceptedAndResponseIsHardened() throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void crossOriginRequestsAreRefusedWhenNoOriginIsConfigured() throws Exception {
        mvc.perform(options("/api/v1/vehicles")
                        .header(HttpHeaders.ORIGIN, "https://attacker.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                // Spring Security answers the preflight itself; without an allow-origin header the
                // browser refuses the cross-origin call.
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS));
    }

    @Test
    void errorsAreProblemDetailsWithoutInternals() throws Exception {
        mvc.perform(get("/api/v1/vehicles/not-a-uuid").header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist());
    }

    @Test
    void devProfilePublishesOpenApiContractWhenAuthenticated() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());

        mvc.perform(get("/v3/api-docs").header(HttpHeaders.AUTHORIZATION, bearer(newUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("EVORA API"))
                .andExpect(jsonPath("$.paths['/api/v1/vehicles']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/me']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/charging-sessions']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/battery-records']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sync/changes']").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/health'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/battery-specs'].get.security", empty()))
                .andExpect(jsonPath("$.paths['/api/v1/battery-specs/{specId}'].get.security", empty()))
                .andExpect(jsonPath("$.paths['/api/v1/stations'].get.security", empty()))
                .andExpect(jsonPath("$.paths['/api/v1/stations/{stationId}'].get.security", empty()))
                .andExpect(jsonPath("$.paths['/api/v1/vehicles'].get.security").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.BatterySpecResponse.required").isArray())
                .andExpect(jsonPath("$.components.schemas.StationResponse.required").isArray());
    }
}
