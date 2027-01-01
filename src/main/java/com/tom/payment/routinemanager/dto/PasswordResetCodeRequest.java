package com.tom.payment.routinemanager.dto;

/** Holds a code: never log it. */
public record PasswordResetCodeRequest(String email, String code) {
}
