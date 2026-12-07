package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.station.StationResponse;
import com.evora.backend.dto.station.StationSearchResponse;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.service.StationService;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shared charging-station catalog (read-only). */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/stations")
public class StationController {

    private final StationService stations;

    public StationController(StationService stations) {
        this.stations = stations;
    }

    @GetMapping
    public StationSearchResponse search(
            @RequestParam BigDecimal minLat, @RequestParam BigDecimal maxLat,
            @RequestParam BigDecimal minLon, @RequestParam BigDecimal maxLon,
            @RequestParam(required = false) ConnectorType connectorType,
            @RequestParam(required = false) BigDecimal minPowerKw,
            @RequestParam(required = false) Integer limit) {
        return stations.search(minLat, maxLat, minLon, maxLon, connectorType, minPowerKw, limit);
    }

    @GetMapping("/{stationId}")
    public StationResponse get(@PathVariable UUID stationId) {
        return stations.get(stationId);
    }
}
