package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.battery.BatteryRecordBatchResponse;
import com.evora.backend.dto.battery.BatteryRecordPageResponse;
import com.evora.backend.dto.battery.BatteryRecordResponse;
import com.evora.backend.dto.battery.CreateBatteryRecordsRequest;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.BatteryRecordService;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Battery readings (state of charge, health, consumption) of the authenticated caller's vehicles. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/battery-records")
public class BatteryRecordController {

    private final BatteryRecordService records;

    public BatteryRecordController(BatteryRecordService records) {
        this.records = records;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BatteryRecordBatchResponse create(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateBatteryRecordsRequest request) {
        return records.create(AuthenticatedUser.from(jwt), request);
    }

    @GetMapping
    public BatteryRecordPageResponse list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID vehicleId,
            @RequestParam(required = false) UUID journeyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Integer limit) {
        return records.list(AuthenticatedUser.from(jwt), vehicleId, journeyId, from, to, limit);
    }

    @GetMapping("/latest")
    public BatteryRecordResponse latest(@AuthenticationPrincipal Jwt jwt, @RequestParam UUID vehicleId) {
        return records.latest(AuthenticatedUser.from(jwt), vehicleId);
    }

    @GetMapping("/{recordId}")
    public BatteryRecordResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID recordId) {
        return records.get(AuthenticatedUser.from(jwt), recordId);
    }
}
