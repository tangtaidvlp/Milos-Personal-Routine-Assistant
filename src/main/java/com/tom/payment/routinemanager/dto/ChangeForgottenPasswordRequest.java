package com.tom.payment.routinemanager.dto;

/** Holds a password and a key: never log it. */
public record ChangeForgottenPasswordRequest(String email, String resetKey, String newPassword) {
}
