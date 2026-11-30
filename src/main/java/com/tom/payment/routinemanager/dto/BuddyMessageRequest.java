package com.tom.payment.routinemanager.dto;

/** One message to Buddy. {@code localTime} is the user's HH:mm (F015); a bad value is ignored. */
public record BuddyMessageRequest(String message, BuddyPageRef page, String localTime) {
}
