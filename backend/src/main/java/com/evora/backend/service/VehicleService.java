package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.checkSyncVersion;
import static com.evora.backend.service.RequestValues.requireExpectedSyncVersion;
import static com.evora.backend.service.RequestValues.resolveIdempotentReplay;

import com.evora.backend.dto.vehicle.CreateVehicleRequest;
import com.evora.backend.dto.vehicle.UpdateVehicleRequest;
import com.evora.backend.dto.vehicle.VehicleResponse;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.enums.TelemetryCapability;
import com.evora.backend.entity.enums.VehicleStatus;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import com.evora.backend.config.DatabaseBacked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vehicles owned by the authenticated user. Every lookup is scoped by the caller's id, and a vehicle that
 * belongs to someone else is reported exactly like a missing one (404).
 * <p>
 * Each mutation increments {@code sync_version} so offline clients can detect server-side changes; the
 * conflict-resolution rules themselves belong to the Phase 4 sync protocol.
 */
@Service
@DatabaseBacked
public class VehicleService {

    private static final String VEHICLE = "Vehicle";

    private final VehicleRepository vehicles;
    private final VehicleBatterySpecRepository specs;
    private final UserProfileService profiles;
    private final UserSyncStateRepository syncStates;

    public VehicleService(
            VehicleRepository vehicles,
            VehicleBatterySpecRepository specs,
            UserProfileService profiles,
            UserSyncStateRepository syncStates) {
        this.vehicles = vehicles;
        this.specs = specs;
        this.profiles = profiles;
        this.syncStates = syncStates;
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> list(AuthenticatedUser user, VehicleStatus status) {
        List<Vehicle> found = status == null
                ? vehicles.findAllByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(user.id())
                : vehicles.findAllByUserIdAndVehicleStatusAndDeletedAtIsNullOrderByCreatedAtAsc(user.id(), status);
        return found.stream().map(VehicleResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse get(AuthenticatedUser user, UUID vehicleId) {
        return VehicleResponse.from(owned(user, vehicleId));
    }

    @Transactional
    public IdempotentResult<VehicleResponse> create(AuthenticatedUser user, CreateVehicleRequest request) {
        profiles.ensureProfile(user);
        syncStates.lockForUpdate(user.id());
        UUID id = request.id() != null ? request.id() : UUID.randomUUID();
        String payloadHash = IdempotencyHashing.forVehicle(id, request);
        if (request.id() != null) {
            syncStates.lockCreateId(id);
            Optional<IdempotentResult<VehicleResponse>> replay = resolveIdempotentReplay(
                    vehicles.findByIdAndUserId(id, user.id()),
                    Vehicle::isDeleted,
                    Vehicle::getCreatePayloadHash,
                    payloadHash,
                    () -> vehicles.existsById(id),
                    VehicleResponse::from);
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        requireSpec(request.batterySpecId());

        Vehicle vehicle = new Vehicle(id);
        vehicle.setUserId(user.id());
        vehicle.setBatterySpecId(request.batterySpecId());
        vehicle.setNickname(request.nickname().strip());
        vehicle.setRegistrationNumber(normalizeRegistration(request.registrationNumber()));
        vehicle.setVin(normalizeVin(request.vin()));
        vehicle.setTelemetryCapability(request.telemetryCapability() != null
                ? request.telemetryCapability() : TelemetryCapability.NONE);
        vehicle.setTelemetryProvider(blankToNull(request.telemetryProvider()));
        if (request.minReserveSocPct() != null) {
            vehicle.setMinReserveSocPct(request.minReserveSocPct());
        }
        if (request.targetChargeSocPct() != null) {
            vehicle.setTargetChargeSocPct(request.targetChargeSocPct());
        }
        vehicle.setClientUpdatedAt(request.clientUpdatedAt());
        vehicle.setCreatePayloadHash(payloadHash);
        checkTelemetry(vehicle);

        boolean hasDefault = vehicles.findByUserIdAndDefaultVehicleTrueAndDeletedAtIsNull(user.id()).isPresent();
        if (Boolean.TRUE.equals(request.defaultVehicle()) || !hasDefault) {
            clearDefault(user.id());
            vehicle.setDefaultVehicle(true);
        }
        return IdempotentResult.created(VehicleResponse.from(vehicles.saveAndFlush(vehicle)));
    }

    @Transactional
    public VehicleResponse update(AuthenticatedUser user, UUID vehicleId, UpdateVehicleRequest request) {
        long expectedVersion = requireExpectedSyncVersion(request.expectedSyncVersion());
        syncStates.lockForUpdate(user.id());
        Vehicle vehicle = owned(user, vehicleId);
        checkSyncVersion("VEHICLE", expectedVersion, vehicle.getSyncVersion(), () -> VehicleResponse.from(vehicle));
        if (request.batterySpecId() != null) {
            requireSpec(request.batterySpecId());
            vehicle.setBatterySpecId(request.batterySpecId());
        }
        if (request.nickname() != null) {
            vehicle.setNickname(request.nickname().strip());
        }
        if (request.registrationNumber() != null) {
            vehicle.setRegistrationNumber(normalizeRegistration(request.registrationNumber()));
        }
        if (request.vin() != null) {
            vehicle.setVin(normalizeVin(request.vin()));
        }
        if (request.telemetryCapability() != null) {
            vehicle.setTelemetryCapability(request.telemetryCapability());
        }
        if (request.telemetryProvider() != null) {
            vehicle.setTelemetryProvider(blankToNull(request.telemetryProvider()));
        }
        if (request.minReserveSocPct() != null) {
            vehicle.setMinReserveSocPct(request.minReserveSocPct());
        }
        if (request.targetChargeSocPct() != null) {
            vehicle.setTargetChargeSocPct(request.targetChargeSocPct());
        }
        if (request.vehicleStatus() != null) {
            vehicle.setVehicleStatus(request.vehicleStatus());
        }
        if (request.clientUpdatedAt() != null) {
            vehicle.setClientUpdatedAt(request.clientUpdatedAt());
        }
        checkTelemetry(vehicle);

        // An archived vehicle is out of use, so it can never be the default: archiving clears the flag, and
        // asking for an archived vehicle to become the default is rejected. No other vehicle is promoted.
        boolean archived = vehicle.getVehicleStatus() == VehicleStatus.ARCHIVED;
        if (archived && Boolean.TRUE.equals(request.defaultVehicle())) {
            throw new InvalidRequestException("defaultVehicle", "an archived vehicle cannot be the default vehicle");
        }
        if (archived) {
            vehicle.setDefaultVehicle(false);
        } else if (Boolean.TRUE.equals(request.defaultVehicle()) && !vehicle.isDefaultVehicle()) {
            clearDefault(user.id());
            vehicle.setDefaultVehicle(true);
        } else if (Boolean.FALSE.equals(request.defaultVehicle())) {
            vehicle.setDefaultVehicle(false);
        }
        vehicle.setSyncVersion(vehicle.getSyncVersion() + 1);
        return VehicleResponse.from(vehicles.saveAndFlush(vehicle));
    }

    /** Soft delete: the row becomes a tombstone so offline clients can learn about the deletion. */
    @Transactional
    public void delete(AuthenticatedUser user, UUID vehicleId, Long expectedSyncVersion) {
        long expectedVersion = requireExpectedSyncVersion(expectedSyncVersion);
        syncStates.lockForUpdate(user.id());
        Vehicle vehicle = owned(user, vehicleId);
        checkSyncVersion("VEHICLE", expectedVersion, vehicle.getSyncVersion(), () -> VehicleResponse.from(vehicle));
        vehicle.setDeletedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        vehicle.setDefaultVehicle(false);
        vehicle.setSyncVersion(vehicle.getSyncVersion() + 1);
        vehicles.saveAndFlush(vehicle);
    }

    private Vehicle owned(AuthenticatedUser user, UUID vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, user.id())
                .orElseThrow(() -> new ResourceNotFoundException(VEHICLE));
    }

    private void requireSpec(UUID specId) {
        if (!specs.existsById(specId)) {
            throw new InvalidRequestException("batterySpecId", "does not reference a known battery specification");
        }
    }

    /**
     * Unsets the current default first and flushes, so the partial unique index
     * {@code uq_vehicles_user_default} never sees two defaults (Hibernate would otherwise run the INSERT
     * before the UPDATE).
     */
    private void clearDefault(UUID userId) {
        vehicles.findByUserIdAndDefaultVehicleTrueAndDeletedAtIsNull(userId).ifPresent(current -> {
            current.setDefaultVehicle(false);
            current.setSyncVersion(current.getSyncVersion() + 1);
            vehicles.saveAndFlush(current);
        });
    }

    private static void checkTelemetry(Vehicle vehicle) {
        if (vehicle.getTelemetryCapability() == TelemetryCapability.NONE && vehicle.getTelemetryProvider() != null) {
            throw new InvalidRequestException("telemetryProvider",
                    "must be empty when telemetryCapability is NONE");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String normalizeRegistration(String value) {
        String stripped = blankToNull(value);
        return stripped == null ? null : stripped.toUpperCase(Locale.ROOT);
    }

    private static String normalizeVin(String value) {
        String stripped = blankToNull(value);
        return stripped == null ? null : stripped.toUpperCase(Locale.ROOT);
    }
}
