package com.evora.backend.controller;

import com.evora.backend.dto.spec.BatterySpecResponse;
import com.evora.backend.entity.enums.VehicleCategory;
import com.evora.backend.service.BatterySpecService;
import java.util.List;
import java.util.UUID;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The shared battery specification catalog (read-only). */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/battery-specs")
public class BatterySpecController {

    private final BatterySpecService specs;

    public BatterySpecController(BatterySpecService specs) {
        this.specs = specs;
    }

    @GetMapping
    public List<BatterySpecResponse> catalog(@RequestParam(required = false) VehicleCategory category) {
        return specs.catalog(category);
    }

    @GetMapping("/{specId}")
    public BatterySpecResponse get(@PathVariable UUID specId) {
        return specs.get(specId);
    }
}
