package com.evora.backend.service;

import com.evora.backend.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Normalisation and checks shared by the services that accept data recorded on the device. */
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
}
