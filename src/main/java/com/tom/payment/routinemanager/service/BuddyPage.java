package com.tom.payment.routinemanager.service;

import java.time.LocalDate;
import java.util.UUID;

import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.funcs.ChatKind;

/** The page the user has open when they talk to Buddy; its data is read from the database (F021). */
public sealed interface BuddyPage {

    record Today(LocalDate date) implements BuddyPage {
    }

    record DefaultRoutine(UUID routineId) implements BuddyPage {
    }

    record Reflection(LocalDate date, ReflectionView view) implements BuddyPage {
    }

    record PersonalTarget() implements BuddyPage {
    }

    /** Profile, Analytics and any page with no plan data (F022). */
    record Other() implements BuddyPage {
    }

    /** Today is quick day-to-day help; every other page is a longer planning or coaching chat. */
    default ChatKind replyKind() {
        return this instanceof Today ? ChatKind.DAY_TO_DAY : ChatKind.DEEP;
    }
}
