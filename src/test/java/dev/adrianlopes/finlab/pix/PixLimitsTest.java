package dev.adrianlopes.finlab.pix;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the day and night windows. No Spring, no database:
 * the "now" is just a parameter, so any hour can be tested.
 */
class PixLimitsTest {

    private static Instant brasilia(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(PixLimits.BRAZIL).toInstant();
    }

    private static OffsetDateTime brasiliaTime(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(PixLimits.BRAZIL).toOffsetDateTime();
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-02T06:00, ",
            "2026-12-02T12:00, ",
            "2026-12-02T19:59, ",
            "2026-12-02T20:00, 2026-12-02T20:00",
            "2026-12-02T23:59, 2026-12-02T20:00",
            "2026-12-03T00:00, 2026-12-02T20:00",
            "2026-12-03T05:59, 2026-12-02T20:00"
    })
    void nightStartsAt8pmAndEndsAt6am(String now, String expectedStart) {
        assertThat(PixLimits.startOfNight(brasilia(now)))
                .isEqualTo(expectedStart == null
                        ? java.util.Optional.empty()
                        : java.util.Optional.of(brasiliaTime(expectedStart)));
    }

    @Test
    void dayStartsAtMidnightInBrasilia() {
        assertThat(PixLimits.startOfDay(brasilia("2026-12-02T23:30"))).isEqualTo(brasiliaTime("2026-12-02T00:00"));
        assertThat(PixLimits.startOfDay(brasilia("2026-12-03T00:10"))).isEqualTo(brasiliaTime("2026-12-03T00:00"));
    }

    @Test
    void windowsFollowBrasiliaEvenWhenUtcIsAnotherDay() {
        // 22:00 in Brasília is already 01:00 of the next day in UTC.
        Instant now = Instant.parse("2026-12-03T01:00:00Z");

        assertThat(PixLimits.startOfDay(now)).isEqualTo(brasiliaTime("2026-12-02T00:00"));
        assertThat(PixLimits.startOfNight(now)).contains(brasiliaTime("2026-12-02T20:00"));
    }
}
