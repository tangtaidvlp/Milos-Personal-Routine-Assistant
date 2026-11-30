package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.tom.payment.routinemanager.model.NoticedKind;

/** A user's active noticed items, newest first (specs/F021-buddy-shared-context/contracts/noticed-items-api.md). */
public record NoticedItemsView(List<Item> items) {

    public record Item(UUID id, NoticedKind kind, String text, LocalDate noticedOn) {
    }
}
