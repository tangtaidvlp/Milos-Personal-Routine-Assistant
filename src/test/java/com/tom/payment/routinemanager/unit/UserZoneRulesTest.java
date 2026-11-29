package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.UserZoneRules;

/** The user's zone and "today" in it (F020). */
class UserZoneRulesTest {

    private static final ZoneId SERVER = ZoneId.of("UTC");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"), SERVER);

    @Test
    void aKnownZoneIsParsed() {
        assertEquals(ZoneId.of("Asia/Ho_Chi_Minh"), UserZoneRules.parse("Asia/Ho_Chi_Minh").orElseThrow());
    }

    @Test
    void blankUnknownOrTooLongIsRefused() {
        assertTrue(UserZoneRules.parse(null).isEmpty());
        assertTrue(UserZoneRules.parse("  ").isEmpty());
        assertTrue(UserZoneRules.parse("Mars/Olympus").isEmpty());
        assertTrue(UserZoneRules.parse("Europe/" + "a".repeat(58)).isEmpty());
        assertTrue(UserZoneRules.parse("+".repeat(65)).isEmpty());
    }

    @Test
    void anUnsetOrInvalidStoredZoneFallsBackToTheServerZone() {
        assertEquals(SERVER, UserZoneRules.zoneOf(null, SERVER));
        assertEquals(SERVER, UserZoneRules.zoneOf("nonsense", SERVER));
        assertEquals(ZoneId.of("Asia/Tokyo"), UserZoneRules.zoneOf("Asia/Tokyo", SERVER));
        assertEquals(LocalDate.of(2026, 11, 18), UserZoneRules.today(CLOCK, null));
    }

    @Test
    void oneInstantIsDifferentDatesAcrossZones() {
        assertEquals(LocalDate.of(2026, 11, 19), UserZoneRules.today(CLOCK, "Pacific/Kiritimati"));
        assertEquals(LocalDate.of(2026, 11, 18), UserZoneRules.today(CLOCK, "Pacific/Pago_Pago"));
        assertEquals(LocalDate.of(2026, 11, 18), UserZoneRules.today(CLOCK, "UTC"));
    }
}
