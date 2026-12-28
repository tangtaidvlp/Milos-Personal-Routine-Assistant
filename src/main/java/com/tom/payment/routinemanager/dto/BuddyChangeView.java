package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tom.payment.routinemanager.model.DefaultRoutine.RoutineTypeEnum;
import com.tom.payment.routinemanager.service.aitools.BuddyChange;

/** What Buddy changed, so the page in view can reload: a day, a default routine, a reflection or the to-dos. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BuddyChangeView(BuddyChange.Scope scope, LocalDate date, RoutineTypeEnum routineType) {

    public static BuddyChangeView from(BuddyChange change) {
        return new BuddyChangeView(change.scope(), change.date(), change.routineType());
    }
}
