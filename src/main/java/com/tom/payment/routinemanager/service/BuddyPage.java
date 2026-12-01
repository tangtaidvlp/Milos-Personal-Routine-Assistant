package com.tom.payment.routinemanager.service;

import java.time.LocalDate;
import java.util.UUID;

import com.tom.payment.routinemanager.dto.ReflectionView;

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
}
