package com.evora.backend.controller;

import com.evora.backend.dto.vehicle.CreateVehicleRequest;
import com.evora.backend.dto.vehicle.UpdateVehicleRequest;
import com.evora.backend.dto.vehicle.VehicleResponse;
import com.evora.backend.entity.enums.VehicleStatus;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.IdempotentResult;
import com.evora.backend.service.VehicleService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Vehicles owned by the authenticated caller. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/vehicles")
public class VehicleController {

    private final VehicleService vehicles;

    public VehicleController(VehicleService vehicles) {
        this.vehicles = vehicles;
    }

    /**
     * Lists the caller's live (not deleted) vehicles, oldest first. {@code status} narrows the list to
     * {@code ACTIVE} or {@code ARCHIVED} vehicles; without it every live vehicle is returned.
     */
    @GetMapping
    public List<VehicleResponse> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "status", required = false) VehicleStatus status) {
        return vehicles.list(AuthenticatedUser.from(jwt), status);
    }

    @GetMapping("/{vehicleId}")
    public VehicleResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID vehicleId) {
        return vehicles.get(AuthenticatedUser.from(jwt), vehicleId);
    }

    @PostMapping
    public ResponseEntity<VehicleResponse> create(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateVehicleRequest request) {
        IdempotentResult<VehicleResponse> result = vehicles.create(AuthenticatedUser.from(jwt), request);
        if (result.replay()) {
            return ResponseEntity.ok().header("Idempotent-Replay", "true").body(result.body());
        }
        return ResponseEntity.created(URI.create("/api/v1/vehicles/" + result.body().id())).body(result.body());
    }

    @PatchMapping("/{vehicleId}")
    public VehicleResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID vehicleId,
            @Valid @RequestBody UpdateVehicleRequest request) {
        return vehicles.update(AuthenticatedUser.from(jwt), vehicleId, request);
    }

    @DeleteMapping("/{vehicleId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID vehicleId,
            @RequestParam(name = "expectedSyncVersion", required = false) Long expectedSyncVersion) {
        vehicles.delete(AuthenticatedUser.from(jwt), vehicleId, expectedSyncVersion);
        return ResponseEntity.noContent().build();
    }
}
