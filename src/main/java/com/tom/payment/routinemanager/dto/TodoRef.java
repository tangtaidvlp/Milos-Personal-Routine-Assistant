package com.tom.payment.routinemanager.dto;

import java.util.UUID;

/** A to-do named in a reply: what Buddy proposes to delete (F030). */
public record TodoRef(UUID id, String title) {
}
