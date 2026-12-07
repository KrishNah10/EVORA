package com.evora.backend.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.enums.AvailabilitySource;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.PowerType;
import com.evora.backend.repository.ChargingConnectorRepository;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.support.AbstractApiIntegrationTest;
import com.evora.backend.support.TestFixtures;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/**
 * {@code /api/v1/stations}: bounding-box discovery over the shared catalog. Each test works in its own random
 * box in the southern ocean, so stations created by other tests in the shared database never interfere.
 */
class StationApiIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private ChargingStationRepository stations;
    @Autowired
    private ChargingConnectorRepository connectors;

    private String token;
    private BigDecimal baseLat;
    private BigDecimal baseLon;

    @BeforeEach
    void setUp() {
        token = bearer(newUser());
        baseLat = BigDecimal.valueOf(-60 + ThreadLocalRandom.current().nextInt(0, 20_000) / 1000.0)
                .setScale(6, RoundingMode.HALF_UP);
        baseLon = BigDecimal.valueOf(-170 + ThreadLocalRandom.current().nextInt(0, 300_000) / 1000.0)
                .setScale(6, RoundingMode.HALF_UP);
    }

    @Test
    void searchReturnsStationsInsideTheBoxWithConnectorsInStableOrder() throws Exception {
        ChargingStation beta = station("Beta Highway Hub", "0.100", "0.100");
        ChargingStation alpha = station("Alpha Fast Charge", "0.200", "0.200");
        station("Outside", "0.900", "0.900");
        connector(alpha, "B", ConnectorType.TYPE_2, PowerType.AC_3_PHASE, "22.00");
        connector(alpha, "A", ConnectorType.CCS2, PowerType.DC, "60.00");
        connector(beta, "1", ConnectorType.CCS2, PowerType.DC, "30.00");

        search("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.stations", hasSize(2)))
                .andExpect(jsonPath("$.stations[0].name").value("Alpha Fast Charge"))
                .andExpect(jsonPath("$.stations[0].availabilitySource").value("ESTIMATED"))
                .andExpect(jsonPath("$.stations[0].connectors", hasSize(2)))
                .andExpect(jsonPath("$.stations[0].connectors[0].connectorCode").value("A"))
                .andExpect(jsonPath("$.stations[0].connectors[0].maxPowerKw").value(60.0))
                .andExpect(jsonPath("$.stations[0].connectors[0].statusSource").value("CACHED_FEED"))
                .andExpect(jsonPath("$.stations[1].name").value("Beta Highway Hub"));
    }

    @Test
    void connectorTypeAndPowerFiltersMatchAnyConnectorAndStillReturnAllConnectors() throws Exception {
        ChargingStation dc = station("DC Station", "0.100", "0.100");
        connector(dc, "1", ConnectorType.CCS2, PowerType.DC, "60.00");
        connector(dc, "2", ConnectorType.TYPE_2, PowerType.AC_3_PHASE, "7.40");
        ChargingStation ac = station("AC Station", "0.200", "0.200");
        connector(ac, "1", ConnectorType.TYPE_2, PowerType.AC_3_PHASE, "7.40");

        search("&connectorType=CCS2")
                .andExpect(jsonPath("$.stations", hasSize(1)))
                .andExpect(jsonPath("$.stations[0].name").value("DC Station"))
                .andExpect(jsonPath("$.stations[0].connectors", hasSize(2)));
        search("&minPowerKw=50").andExpect(jsonPath("$.stations", hasSize(1)));
        search("&connectorType=TYPE_2").andExpect(jsonPath("$.stations", hasSize(2)));
        search("&connectorType=TYPE_2&minPowerKw=50").andExpect(jsonPath("$.stations", hasSize(0)));
    }

    @Test
    void stationsWithoutAnyConnectorAreNotReturnedBySearch() throws Exception {
        station("Empty Shell", "0.100", "0.100");
        search("").andExpect(jsonPath("$.stations", hasSize(0)));
    }

    @Test
    void resultsBeyondTheLimitAreFlaggedAsTruncated() throws Exception {
        for (String name : new String[] {"C", "A", "B"}) {
            connector(station(name, "0.100", "0.100"), "1", ConnectorType.CCS2, PowerType.DC, "50.00");
        }
        search("&limit=2")
                .andExpect(jsonPath("$.truncated").value(true))
                .andExpect(jsonPath("$.stations", hasSize(2)))
                .andExpect(jsonPath("$.stations[0].name").value("A"))
                .andExpect(jsonPath("$.stations[1].name").value("B"));
        search("&limit=3").andExpect(jsonPath("$.truncated").value(false));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "box too tall          | minLat=10&maxLat=12.5&minLon=70&maxLon=71 | maxLat",
            "box too wide          | minLat=10&maxLat=11&minLon=70&maxLon=72.01 | maxLon",
            "min above max         | minLat=11&maxLat=10&minLon=70&maxLon=71   | maxLat",
            "latitude out of range | minLat=90&maxLat=91&minLon=70&maxLon=71   | maxLat",
            "limit zero            | minLat=10&maxLat=11&minLon=70&maxLon=71&limit=0 | limit",
            "limit too large       | minLat=10&maxLat=11&minLon=70&maxLon=71&limit=201 | limit",
            "negative power        | minLat=10&maxLat=11&minLon=70&maxLon=71&minPowerKw=-1 | minPowerKw"})
    void invalidSearchesAreRejectedWithTheOffendingField(String label, String query, String field) throws Exception {
        mvc.perform(get("/api/v1/stations?" + query).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    @Test
    void missingOrMalformedParametersAreBadRequests() throws Exception {
        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71&connectorType=PLUG")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getReturnsOneStationOr404() throws Exception {
        ChargingStation station = station("Single", "0.100", "0.100");
        connector(station, "1", ConnectorType.BHARAT_DC_001, PowerType.DC, "15.00");
        mvc.perform(get("/api/v1/stations/" + station.getId()).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(station.getId().toString()))
                .andExpect(jsonPath("$.connectors[0].connectorType").value("BHARAT_DC_001"));
        mvc.perform(get("/api/v1/stations/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
    }

    @Test
    void stationsArePublicIgnoreAuthorizationAndExposeSeparateCacheControl() throws Exception {
        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("max-age=60")));
        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.invalid"))
                .andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/stations")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions search(String extra) throws Exception {
        String box = "minLat=%s&maxLat=%s&minLon=%s&maxLon=%s".formatted(
                baseLat, baseLat.add(BigDecimal.ONE), baseLon, baseLon.add(BigDecimal.ONE));
        return mvc.perform(get("/api/v1/stations?" + box + extra).header(HttpHeaders.AUTHORIZATION, token));
    }

    private ChargingStation station(String name, String latOffset, String lonOffset) {
        ChargingStation station = TestFixtures.station();
        station.setName(name);
        station.setLatitude(baseLat.add(new BigDecimal(latOffset)));
        station.setLongitude(baseLon.add(new BigDecimal(lonOffset)));
        return stations.saveAndFlush(station);
    }

    private void connector(ChargingStation station, String code, ConnectorType type, PowerType power, String kw) {
        ChargingConnector connector = TestFixtures.connector(station.getId(), code);
        connector.setConnectorType(type);
        connector.setPowerType(power);
        connector.setMaxPowerKw(new BigDecimal(kw));
        connector.setStatusSource(AvailabilitySource.CACHED_FEED);
        connectors.saveAndFlush(connector);
    }
}
