package com.evora.backend.service;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.station.ConnectorResponse;
import com.evora.backend.dto.station.NearbyStationsResponse;
import com.evora.backend.dto.station.StationResponse;
import com.evora.backend.dto.station.StationSearchResponse;
import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.ChargingConnectorRepository;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.repository.StationNearbyQueries;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only discovery over the shared charging-station catalog.
 * <p>
 * Searches are bounded: a box may span at most {@value #MAX_SPAN_DEGREES} degrees of latitude and of longitude
 * (roughly 220 km), and return at most {@value #MAX_LIMIT} stations, so the catalog cannot be dumped in one call.
 */
@Service
@DatabaseBacked
public class StationService {

    static final int DEFAULT_LIMIT = 100;
    static final int MAX_LIMIT = 200;
    static final double MAX_SPAN_DEGREES = 2.0;
    static final BigDecimal DEFAULT_RADIUS_KM = new BigDecimal("25");
    static final BigDecimal MAX_RADIUS_KM = new BigDecimal("100");
    static final int DEFAULT_NEARBY_LIMIT = 50;
    /** Same Earth radius as the journey estimate, so distances agree across the API. */
    private static final double EARTH_RADIUS_KM = JourneyEstimateService.EARTH_RADIUS_KM;
    private static final double KM_PER_DEGREE_LATITUDE = Math.PI * EARTH_RADIUS_KM / 180;
    private static final BigDecimal MAX_SPAN = BigDecimal.valueOf(MAX_SPAN_DEGREES);

    private final ChargingStationRepository stations;
    private final StationNearbyQueries nearbyQueries;
    private final ChargingConnectorRepository connectors;

    public StationService(ChargingStationRepository stations, ChargingConnectorRepository connectors,
            StationNearbyQueries nearbyQueries) {
        this.nearbyQueries = nearbyQueries;
        this.stations = stations;
        this.connectors = connectors;
    }

    /**
     * Stations inside the box with at least one connector matching {@code connectorType} (any type when null)
     * and delivering at least {@code minPowerKw} (any power when null). Each result lists all its connectors.
     */
    @Transactional(readOnly = true)
    public StationSearchResponse search(BigDecimal minLatitude, BigDecimal maxLatitude, BigDecimal minLongitude,
            BigDecimal maxLongitude, ConnectorType connectorType, BigDecimal minPowerKw, Integer limit) {
        checkRange("minLat", minLatitude, 90);
        checkRange("maxLat", maxLatitude, 90);
        checkRange("minLon", minLongitude, 180);
        checkRange("maxLon", maxLongitude, 180);
        checkSpan("maxLat", minLatitude, maxLatitude);
        checkSpan("maxLon", minLongitude, maxLongitude);
        if (minPowerKw != null && minPowerKw.signum() < 0) {
            throw new InvalidRequestException("minPowerKw", "must not be negative");
        }
        int max = limit == null ? DEFAULT_LIMIT : limit;
        if (max < 1 || max > MAX_LIMIT) {
            throw new InvalidRequestException("limit", "must be between 1 and " + MAX_LIMIT);
        }
        Set<ConnectorType> types = connectorType == null ? EnumSet.allOf(ConnectorType.class) : EnumSet.of(connectorType);

        // One extra row tells us whether the result was cut off.
        List<ChargingStation> found = stations.searchBoundingBox(minLatitude, maxLatitude, minLongitude, maxLongitude,
                types, minPowerKw == null ? BigDecimal.ZERO : minPowerKw, Limit.of(max + 1));
        boolean truncated = found.size() > max;
        List<ChargingStation> page = truncated ? found.subList(0, max) : found;
        return new StationSearchResponse(withConnectors(page), truncated);
    }

    /**
     * Stations with a matching connector within {@code radiusKm} (25 km by default, at most 100 km) of a point,
     * nearest first by great-circle distance. The search box is clamped at the poles and at the antimeridian.
     */
    @Transactional(readOnly = true)
    public NearbyStationsResponse nearby(BigDecimal latitude, BigDecimal longitude, BigDecimal radiusKm,
            ConnectorType connectorType, BigDecimal minPowerKw, Integer limit) {
        checkRange("latitude", latitude, 90);
        checkRange("longitude", longitude, 180);
        BigDecimal radius = radiusKm == null ? DEFAULT_RADIUS_KM : radiusKm;
        if (radius.signum() <= 0 || radius.compareTo(MAX_RADIUS_KM) > 0) {
            throw new InvalidRequestException("radiusKm", "must be greater than 0 and at most " + MAX_RADIUS_KM);
        }
        if (minPowerKw != null && minPowerKw.signum() < 0) {
            throw new InvalidRequestException("minPowerKw", "must not be negative");
        }
        int max = limit == null ? DEFAULT_NEARBY_LIMIT : limit;
        if (max < 1 || max > MAX_LIMIT) {
            throw new InvalidRequestException("limit", "must be between 1 and " + MAX_LIMIT);
        }
        Set<ConnectorType> types = connectorType == null ? EnumSet.allOf(ConnectorType.class) : EnumSet.of(connectorType);

        double lat = latitude.doubleValue();
        double lon = longitude.doubleValue();
        double r = radius.doubleValue();
        double latDelta = r / KM_PER_DEGREE_LATITUDE;
        double cosLat = Math.cos(Math.toRadians(lat));
        // Near a pole every longitude can be within the radius.
        double lonDelta = cosLat < 1e-6 ? 180 : Math.min(180, latDelta / cosLat);
        List<StationNearbyQueries.Hit> hits = nearbyQueries.nearby(lat, lon, r, EARTH_RADIUS_KM,
                Math.max(-90, lat - latDelta), Math.min(90, lat + latDelta),
                Math.max(-180, lon - lonDelta), Math.min(180, lon + lonDelta),
                types, minPowerKw == null ? BigDecimal.ZERO : minPowerKw, max + 1);

        boolean truncated = hits.size() > max;
        List<StationNearbyQueries.Hit> page = truncated ? hits.subList(0, max) : hits;
        Map<UUID, ChargingStation> byId = stations.findAllById(page.stream().map(StationNearbyQueries.Hit::stationId)
                        .toList()).stream()
                .collect(Collectors.toMap(ChargingStation::getId, station -> station));
        List<ChargingStation> ordered = page.stream().map(hit -> byId.get(hit.stationId())).toList();
        List<StationResponse> responses = withConnectors(ordered);
        List<NearbyStationsResponse.NearbyStation> result = new ArrayList<>(page.size());
        for (int i = 0; i < page.size(); i++) {
            result.add(new NearbyStationsResponse.NearbyStation(
                    BigDecimal.valueOf(page.get(i).distanceKm()).setScale(3, RoundingMode.HALF_UP), responses.get(i)));
        }
        return new NearbyStationsResponse(latitude, longitude, radius, "STRAIGHT_LINE", result, truncated);
    }

    @Transactional(readOnly = true)
    public StationResponse get(UUID stationId) {
        ChargingStation station = stations.findById(stationId)
                .orElseThrow(() -> new ResourceNotFoundException("Charging station"));
        return StationResponse.from(station, connectors.findAllByStationIdOrderByConnectorCodeAsc(stationId).stream()
                .map(ConnectorResponse::from)
                .toList());
    }

    private List<StationResponse> withConnectors(List<ChargingStation> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<ConnectorResponse>> byStation = connectors
                .findAllByStationIdInOrderByConnectorCodeAsc(page.stream().map(ChargingStation::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(ChargingConnector::getStationId,
                        Collectors.mapping(ConnectorResponse::from, Collectors.toList())));
        return page.stream()
                .map(station -> StationResponse.from(station, byStation.getOrDefault(station.getId(), List.of())))
                .toList();
    }

    private static void checkRange(String field, BigDecimal value, int bound) {
        if (value.abs().compareTo(BigDecimal.valueOf(bound)) > 0) {
            throw new InvalidRequestException(field, "must be between -" + bound + " and " + bound);
        }
    }

    private static void checkSpan(String field, BigDecimal min, BigDecimal max) {
        if (max.compareTo(min) < 0) {
            throw new InvalidRequestException(field, "must not be less than the minimum");
        }
        if (max.subtract(min).compareTo(MAX_SPAN) > 0) {
            throw new InvalidRequestException(field, "box may span at most " + MAX_SPAN_DEGREES + " degrees");
        }
    }
}
