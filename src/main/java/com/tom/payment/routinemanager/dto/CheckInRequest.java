package com.tom.payment.routinemanager.dto;

/** Body of the check-in call (F023, optional): the user's local time as "HH:mm"; a missing or malformed one is ignored. */
public record CheckInRequest(String localTime) {
}
