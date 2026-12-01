package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.BuddyPageRef;
import com.tom.payment.routinemanager.dto.BuddyPageRef.Kind;
import com.tom.payment.routinemanager.funcs.BuddyPageRules;

/** Rule: which pages a Buddy message may name, and which fields each page needs (F022). */
class BuddyPageRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    @Test
    void aMissingPageOrKindIsRefused() {
        assertRefused(null, "page is required");
        assertRefused(new BuddyPageRef(null, TODAY, null), "page is required");
    }

    @Test
    void todayAndReflectionNeedADate() {
        assertRefused(new BuddyPageRef(Kind.TODAY, null, null), "page.date is required");
        assertRefused(new BuddyPageRef(Kind.REFLECTION, null, null), "page.date is required");
    }

    @Test
    void defaultRoutineNeedsAnId() {
        assertRefused(new BuddyPageRef(Kind.DEFAULT_ROUTINE, null, null), "page.routineId is required");
    }

    @Test
    void reflectionOnAFutureDayIsRefusedButTodayIsFine() {
        assertRefused(new BuddyPageRef(Kind.REFLECTION, TODAY.plusDays(1), null), "You can reflect once the day has happened");
        assertEquals(TODAY, BuddyPageRules.parse(new BuddyPageRef(Kind.REFLECTION, TODAY, null), TODAY, true).date());
        assertEquals(TODAY.plusDays(3), BuddyPageRules.parse(new BuddyPageRef(Kind.TODAY, TODAY.plusDays(3), null), TODAY, true).date());
    }

    @Test
    void reflectionPageIsTodayPageWhileReflectionIsOff() {
        LocalDate future = TODAY.plusDays(2);
        BuddyPageRef past = BuddyPageRules.parse(new BuddyPageRef(Kind.REFLECTION, TODAY.minusDays(1), null), TODAY, false);
        assertEquals(Kind.TODAY, past.kind());
        assertEquals(TODAY.minusDays(1), past.date());
        BuddyPageRef ahead = BuddyPageRules.parse(new BuddyPageRef(Kind.REFLECTION, future, null), TODAY, false);
        assertEquals(Kind.TODAY, ahead.kind());
        assertEquals(future, ahead.date());
        assertEquals(Kind.REFLECTION, BuddyPageRules.parse(new BuddyPageRef(Kind.REFLECTION, TODAY, null), TODAY, true).kind());
    }

    @Test
    void fieldsAKindDoesNotUseAreIgnored() {
        UUID id = UUID.randomUUID();
        BuddyPageRef today = BuddyPageRules.parse(new BuddyPageRef(Kind.TODAY, TODAY, id), TODAY, true);
        assertNull(today.routineId());
        BuddyPageRef routine = BuddyPageRules.parse(new BuddyPageRef(Kind.DEFAULT_ROUTINE, TODAY, id), TODAY, true);
        assertNull(routine.date());
        assertEquals(id, routine.routineId());
        BuddyPageRef other = BuddyPageRules.parse(new BuddyPageRef(Kind.OTHER, TODAY, id), TODAY, true);
        assertNull(other.date());
        assertNull(other.routineId());
        assertNull(BuddyPageRules.parse(new BuddyPageRef(Kind.PERSONAL_TARGET, TODAY, id), TODAY, true).date());
    }

    private static void assertRefused(BuddyPageRef ref, String message) {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> BuddyPageRules.parse(ref, TODAY, true));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
        assertEquals(message, e.getReason());
    }
}
