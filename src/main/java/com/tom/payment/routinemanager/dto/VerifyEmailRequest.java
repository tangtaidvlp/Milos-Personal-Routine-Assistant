package com.tom.payment.routinemanager.dto;

/** Holds a password: never log it. */
public record VerifyEmailRequest(String email, String password, String code) {
}
