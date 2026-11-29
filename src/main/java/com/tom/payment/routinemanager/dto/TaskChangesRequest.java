package com.tom.payment.routinemanager.dto;

import java.util.List;
import java.util.UUID;

/** Task changes applied to one routine in one transaction (F018). Null lists count as empty. */
public record TaskChangesRequest(
        List<RoutineTaskInput> create,
        List<RoutineTaskInput> update,
        List<UUID> delete) {

    public TaskChangesRequest {
        create = create == null ? List.of() : create;
        update = update == null ? List.of() : update;
        delete = delete == null ? List.of() : delete;
    }
}
