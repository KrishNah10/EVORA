package com.evora.backend.controller;

import com.evora.backend.dto.spec.BatterySpecResponse;
import com.evora.backend.entity.enums.VehicleCategory;
import com.evora.backend.service.BatterySpecService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The shared battery specification catalog (public read-only, cache max-age 5 minutes). */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/battery-specs")
public class BatterySpecController {

    private final BatterySpecService specs;
    private final CacheControl cacheControl;

    public BatterySpecController(
            BatterySpecService specs,
            @Value("${evora.cache.battery-spec-max-age:300s}") Duration cacheMaxAge) {
        this.specs = specs;
        this.cacheControl = CacheControl.maxAge(cacheMaxAge).cachePublic();
    }

    /**
     * Verified catalogue entries. {@code make} and {@code model} narrow the list (exact, case-insensitive) so a
     * client can offer every battery variant and generation of one model.
     */
    @GetMapping
    @Operation(summary = "List EV battery specification catalog", security = {})
    public ResponseEntity<List<BatterySpecResponse>> catalog(
            @RequestParam(required = false) VehicleCategory category,
            @RequestParam(required = false) @Size(max = 100) String make,
            @RequestParam(required = false) @Size(max = 100) String model) {
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .body(specs.catalog(category, make, model));
    }

    @GetMapping("/{specId}")
    @Operation(summary = "Get EV battery specification detail", security = {})
    public ResponseEntity<BatterySpecResponse> get(@PathVariable UUID specId) {
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .body(specs.get(specId));
    }
}
