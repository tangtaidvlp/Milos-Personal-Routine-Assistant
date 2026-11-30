package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.util.UUID;

/** The page the user has open when they message Buddy (F022); validated by {@code BuddyPageRules}. */
public record BuddyPageRef(Kind kind, LocalDate date, UUID routineId) {

    public enum Kind { TODAY, REFLECTION, DEFAULT_ROUTINE, PERSONAL_TARGET, OTHER }
}
