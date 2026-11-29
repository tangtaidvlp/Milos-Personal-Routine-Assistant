package com.tom.payment.routinemanager.dto;

import java.util.List;
import java.util.UUID;

/** Ids of the created tasks, in the order of the request's {@code create} list. */
public record TaskChangesResult(List<UUID> createdIds) {}
