package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.station.NearbyStationsResponse;
import com.evora.backend.dto.station.StationResponse;
import com.evora.backend.dto.station.StationSearchResponse;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.service.StationService;
import io.swagger.v3.oas.annotations.Operation;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shared charging-station catalog (public read-only, cache policy configured independently). */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/stations")
public class StationController {

    private final StationService stations;
    private final CacheControl cacheControl;

    public StationController(
            StationService stations,
            @Value("${evora.cache.station-max-age:60s}") Duration cacheMaxAge) {
        this.stations = stations;
        this.cacheControl = CacheControl.maxAge(cacheMaxAge).cachePublic();
    }

    @GetMapping
    @Operation(summary = "Search charging stations within bounding box", security = {})
    public ResponseEntity<StationSearchResponse> search(
            @RequestParam BigDecimal minLat, @RequestParam BigDecimal maxLat,
            @RequestParam BigDecimal minLon, @RequestParam BigDecimal maxLon,
            @RequestParam(required = false) ConnectorType connectorType,
            @RequestParam(required = false) BigDecimal minPowerKw,
            @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .body(stations.search(minLat, maxLat, minLon, maxLon, connectorType, minPowerKw, limit));
    }

    @GetMapping("/nearby")
    @Operation(summary = "Charging stations within a radius of a point, nearest first", security = {})
    public ResponseEntity<NearbyStationsResponse> nearby(
            @RequestParam BigDecimal latitude, @RequestParam BigDecimal longitude,
            @RequestParam(required = false) BigDecimal radiusKm,
            @RequestParam(required = false) ConnectorType connectorType,
            @RequestParam(required = false) BigDecimal minPowerKw,
            @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .body(stations.nearby(latitude, longitude, radiusKm, connectorType, minPowerKw, limit));
    }

    @GetMapping("/{stationId}")
    @Operation(summary = "Get charging station detail", security = {})
    public ResponseEntity<StationResponse> get(@PathVariable UUID stationId) {
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .body(stations.get(stationId));
    }
}
