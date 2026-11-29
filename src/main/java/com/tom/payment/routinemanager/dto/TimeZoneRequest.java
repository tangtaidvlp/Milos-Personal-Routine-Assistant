package com.tom.payment.routinemanager.dto;

/** Body of {@code PUT /api/v1/users/{userId}/time-zone}: the device's IANA zone id. */
public record TimeZoneRequest(String timeZone) {
}
