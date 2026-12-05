package dev.adrianlopes.finlab.pix;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * Pix limits, like the ones Brazilian banks apply:
 * at most R$ 5.000,00 per day and R$ 1.000,00 during the night (8 p.m. to 6 a.m.).
 * Days and nights follow Brasília time, wherever the server runs.
 */
public final class PixLimits {

    public static final BigDecimal DAILY = new BigDecimal("5000.00");
    public static final BigDecimal NIGHT = new BigDecimal("1000.00");
    public static final ZoneId BRAZIL = ZoneId.of("America/Sao_Paulo");

    private static final LocalTime NIGHT_STARTS = LocalTime.of(20, 0);
    private static final LocalTime NIGHT_ENDS = LocalTime.of(6, 0);

    private PixLimits() {
        // only constants and static helpers
    }

    /** Midnight of the current day, in Brasília time. */
    public static OffsetDateTime startOfDay(Instant now) {
        return now.atZone(BRAZIL).toLocalDate().atStartOfDay(BRAZIL).toOffsetDateTime();
    }

    /**
     * When the current night started (8 p.m.), or empty during the day.
     * At 1 a.m. the night started at 8 p.m. of the previous day.
     */
    public static Optional<OffsetDateTime> startOfNight(Instant now) {
        ZonedDateTime local = now.atZone(BRAZIL);
        LocalTime time = local.toLocalTime();
        if (!time.isBefore(NIGHT_STARTS)) {
            return Optional.of(local.toLocalDate().atTime(NIGHT_STARTS).atZone(BRAZIL).toOffsetDateTime());
        }
        if (time.isBefore(NIGHT_ENDS)) {
            return Optional.of(local.toLocalDate().minusDays(1).atTime(NIGHT_STARTS).atZone(BRAZIL).toOffsetDateTime());
        }
        return Optional.empty();
    }
}
