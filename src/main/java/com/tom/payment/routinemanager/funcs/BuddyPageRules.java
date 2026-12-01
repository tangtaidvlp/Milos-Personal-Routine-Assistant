package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.BuddyPageRef;

/** Checks the page a chat message says is in view (F022). Pure: no database. */
public final class BuddyPageRules {

    private BuddyPageRules() {
    }

    /**
     * @param today the user's today (F020)
     * @param reflectionEnabled false (F024): a REFLECTION page is read as the TODAY page of the same date
     * @return the page with the fields its kind doesn't use removed
     * @throws ResponseStatusException 400 when the page is missing or incomplete
     */
    public static BuddyPageRef parse(BuddyPageRef ref, LocalDate today, boolean reflectionEnabled) {
        if (ref == null || ref.kind() == null) {
            throw bad("page is required");
        }
        return switch (ref.kind()) {
            case TODAY -> new BuddyPageRef(ref.kind(), requireDate(ref), null);
            case REFLECTION -> {
                if (!reflectionEnabled) {
                    yield new BuddyPageRef(BuddyPageRef.Kind.TODAY, requireDate(ref), null);
                }
                LocalDate date = requireDate(ref);
                if (DayRules.isFuture(date, today)) {
                    throw bad("You can reflect once the day has happened");
                }
                yield new BuddyPageRef(ref.kind(), date, null);
            }
            case DEFAULT_ROUTINE -> {
                if (ref.routineId() == null) {
                    throw bad("page.routineId is required");
                }
                yield new BuddyPageRef(ref.kind(), null, ref.routineId());
            }
            case PERSONAL_TARGET, OTHER -> new BuddyPageRef(ref.kind(), null, null);
        };
    }

    private static LocalDate requireDate(BuddyPageRef ref) {
        if (ref.date() == null) {
            throw bad("page.date is required");
        }
        return ref.date();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
