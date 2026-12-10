package com.evora.backend.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/**
 * {@code GET /api/v1/stations/nearby}: radius search, nearest first, with straight-line distances. Each test works
 * around its own random point near Antarctica, away from the boxes the other station tests use.
 */
class StationNearbyApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String NEARBY = "/api/v1/stations/nearby";

    @Autowired
    private ChargingStationRepository stations;
    @Autowired
    private ChargingConnectorRepository connectors;

    private BigDecimal lat;
    private BigDecimal lon;

    @BeforeEach
    void setUp() {
        lat = BigDecimal.valueOf(-70 + ThreadLocalRandom.current().nextInt(0, 5_000) / 1000.0)
                .setScale(6, RoundingMode.HALF_UP);
        lon = BigDecimal.valueOf(-170 + ThreadLocalRandom.current().nextInt(0, 340_000) / 1000.0)
                .setScale(6, RoundingMode.HALF_UP);
    }

    @Test
    void stationsInsideTheRadiusComeBackNearestFirstWithDistances() throws Exception {
        // Pure latitude offsets: distance = offset x pi x 6371.0088 / 180.
        connector(station("Far", "0.300", "0"), ConnectorType.CCS2, "60.00");
        connector(station("Near", "0.010", "0"), ConnectorType.TYPE_2, "22.00");
        connector(station("Middle", "0.050", "0"), ConnectorType.CCS2, "120.00");
        station("No connectors", "0.020", "0");

        nearby("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.radiusKm").value(25))
                .andExpect(jsonPath("$.distanceBasis").value("STRAIGHT_LINE"))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.stations", hasSize(2)))
                .andExpect(jsonPath("$.stations[0].station.name").value("Near"))
                .andExpect(jsonPath("$.stations[0].distanceKm").value(1.112))
                .andExpect(jsonPath("$.stations[0].station.connectors[0].statusSource").value("CACHED_FEED"))
                .andExpect(jsonPath("$.stations[1].station.name").value("Middle"))
                .andExpect(jsonPath("$.stations[1].distanceKm").value(5.56));

        nearby("&radiusKm=50")
                .andExpect(jsonPath("$.stations", hasSize(3)))
                .andExpect(jsonPath("$.stations[2].station.name").value("Far"))
                .andExpect(jsonPath("$.stations[2].distanceKm").value(33.359));
    }

    @Test
    void theRadiusIsACircleNotTheSearchBox() throws Exception {
        // 0.17 deg north and 0.17 deg-of-latitude east: each leg is about 18.9 km, the diagonal about 26.7 km.
        double cos = Math.cos(Math.toRadians(lat.doubleValue()));
        String east = BigDecimal.valueOf(0.17 / cos).setScale(6, RoundingMode.HALF_UP).toPlainString();
        connector(station("Corner", "0.170", east), ConnectorType.CCS2, "60.00");
        connector(station("North", "0.170", "0"), ConnectorType.CCS2, "60.00");
        nearby("")
                .andExpect(jsonPath("$.stations", hasSize(1)))
                .andExpect(jsonPath("$.stations[0].station.name").value("North"));
    }

    @Test
    void connectorFiltersAndTheLimitApply() throws Exception {
        connector(station("Slow", "0.010", "0"), ConnectorType.TYPE_2, "7.40");
        connector(station("Fast", "0.020", "0"), ConnectorType.CCS2, "150.00");
        connector(station("Fast too", "0.030", "0"), ConnectorType.CCS2, "60.00");

        nearby("&connectorType=CCS2&minPowerKw=100")
                .andExpect(jsonPath("$.stations", hasSize(1)))
                .andExpect(jsonPath("$.stations[0].station.name").value("Fast"));
        nearby("&limit=1")
                .andExpect(jsonPath("$.stations", hasSize(1)))
                .andExpect(jsonPath("$.stations[0].station.name").value("Slow"))
                .andExpect(jsonPath("$.truncated").value(true));
    }

    @Test
    void invalidSearchesAreRejectedWithTheOffendingField() throws Exception {
        expectField("latitude=91&longitude=0", "latitude");
        expectField("latitude=0&longitude=-181", "longitude");
        expectField("latitude=0&longitude=0&radiusKm=0", "radiusKm");
        expectField("latitude=0&longitude=0&radiusKm=100.5", "radiusKm");
        expectField("latitude=0&longitude=0&minPowerKw=-1", "minPowerKw");
        expectField("latitude=0&longitude=0&limit=201", "limit");
        mvc.perform(get(NEARBY + "?latitude=0")).andExpect(status().isBadRequest());
        mvc.perform(get(NEARBY + "?latitude=0&longitude=0&connectorType=PLUG")).andExpect(status().isBadRequest());
    }

    @Test
    void nearbyIsPublicLikeTheRestOfTheCatalog() throws Exception {
        mvc.perform(get(NEARBY + "?latitude=10&longitude=70"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=60")));
        mvc.perform(get(NEARBY + "?latitude=10&longitude=70").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.token"))
                .andExpect(status().isOk());
    }

    @Test
    void searchingAtAPoleDoesNotFail() throws Exception {
        mvc.perform(get(NEARBY + "?latitude=90&longitude=0&radiusKm=100")).andExpect(status().isOk());
        mvc.perform(get(NEARBY + "?latitude=-89.9999&longitude=179.9999&radiusKm=100")).andExpect(status().isOk());
    }

    private void expectField(String query, String field) throws Exception {
        mvc.perform(get(NEARBY + "?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private ResultActions nearby(String extra) throws Exception {
        return mvc.perform(get(NEARBY + "?latitude=" + lat + "&longitude=" + lon + extra));
    }

    private ChargingStation station(String name, String latOffset, String lonOffset) {
        ChargingStation station = TestFixtures.station();
        station.setName(name);
        station.setLatitude(lat.add(new BigDecimal(latOffset)));
        station.setLongitude(lon.add(new BigDecimal(lonOffset)));
        return stations.saveAndFlush(station);
    }

    private void connector(ChargingStation station, ConnectorType type, String kw) {
        ChargingConnector connector = TestFixtures.connector(station.getId(), "1");
        connector.setConnectorType(type);
        connector.setPowerType(type == ConnectorType.TYPE_2 ? PowerType.AC_3_PHASE : PowerType.DC);
        connector.setMaxPowerKw(new BigDecimal(kw));
        connector.setStatusSource(AvailabilitySource.CACHED_FEED);
        connectors.saveAndFlush(connector);
    }
}
