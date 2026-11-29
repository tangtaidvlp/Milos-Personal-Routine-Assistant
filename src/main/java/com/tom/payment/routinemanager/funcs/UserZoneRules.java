package com.tom.payment.routinemanager.funcs;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * The user's time zone and "today" in it (specs/F020-activity-history). A zone that was never
 * received (null) or is no longer valid falls back to the server zone.
 */
public final class UserZoneRules {

    public static final int MAX_LENGTH = 64;

    private UserZoneRules() {
    }

    /** The zone for this id, or empty when it is blank, longer than {@link #MAX_LENGTH} or unknown. */
    public static Optional<ZoneId> parse(String id) {
        if (id == null || id.isBlank() || id.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        try {
            return Optional.of(ZoneId.of(id));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }

    public static ZoneId zoneOf(String stored, ZoneId fallback) {
        return parse(stored).orElse(fallback);
    }

    /** The user's local date at the clock's instant. */
    public static LocalDate today(Clock clock, String stored) {
        return LocalDate.ofInstant(clock.instant(), zoneOf(stored, clock.getZone()));
    }
}
