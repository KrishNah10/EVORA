package com.evora.backend.service;

import com.evora.backend.exception.IdempotencyConflictException;
import com.evora.backend.exception.InvalidRequestException;
import com.evora.backend.exception.ResourceDeletedException;
import com.evora.backend.exception.SyncVersionConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Normalisation, idempotency, and concurrency checks shared by mutating domain services. */
final class RequestValues {

    /** Tolerated client clock skew for timestamps observed on the device. */
    static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private RequestValues() {
    }

    /** A time the device observed: not in the future (beyond {@link #CLOCK_SKEW}), at database precision. */
    static Instant observed(String field, Instant value) {
        if (value == null) {
            return null;
        }
        if (value.isAfter(Instant.now().plus(CLOCK_SKEW))) {
            throw new InvalidRequestException(field, "must not be in the future");
        }
        return value.truncatedTo(ChronoUnit.MICROS);
    }

    static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** Coordinates are stored with 6 decimal places (about 0.1 m). */
    static BigDecimal coordinate(BigDecimal value) {
        return value == null ? null : value.setScale(6, RoundingMode.HALF_UP);
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static long requireExpectedSyncVersion(Long expectedSyncVersion) {
        if (expectedSyncVersion == null || expectedSyncVersion < 1) {
            throw new InvalidRequestException("expectedSyncVersion", "is required and must be at least 1");
        }
        return expectedSyncVersion;
    }

    static void checkSyncVersion(
            String resourceType, long expectedSyncVersion, long currentSyncVersion, Supplier<Object> currentRecord) {
        if (expectedSyncVersion != currentSyncVersion) {
            throw new SyncVersionConflictException(
                    resourceType, expectedSyncVersion, currentSyncVersion, currentRecord.get());
        }
    }

    static <E, R> Optional<IdempotentResult<R>> resolveIdempotentReplay(
            Optional<E> ownedExisting,
            Predicate<E> isDeleted,
            Function<E, String> hashExtractor,
            String incomingHash,
            BooleanSupplier existsGlobally,
            Function<E, R> responseMapper) {
        if (ownedExisting.isPresent()) {
            E existing = ownedExisting.get();
            if (isDeleted.test(existing)) {
                throw new ResourceDeletedException();
            }
            String storedHash = hashExtractor.apply(existing);
            if (storedHash != null && storedHash.equals(incomingHash)) {
                return Optional.of(IdempotentResult.replay(responseMapper.apply(existing)));
            }
            throw new IdempotencyConflictException();
        }
        if (existsGlobally.getAsBoolean()) {
            throw new IdempotencyConflictException();
        }
        return Optional.empty();
    }
}
