package com.tom.payment.routinemanager.service;

import java.util.UUID;

/** What an AI call is given: the signed-in user (for tools) and the one system text (F021). */
public record BuddyPrompt(UUID userId, String systemText) {
}
