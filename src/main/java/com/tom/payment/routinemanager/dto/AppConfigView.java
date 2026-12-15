package com.tom.payment.routinemanager.dto;

/** App-wide settings the frontend needs (F024, F028). Not user data. */
public record AppConfigView(boolean reflectionEnabled, int aheadPlanDays) {
}
