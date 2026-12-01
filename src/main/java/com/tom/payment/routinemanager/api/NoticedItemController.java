package com.tom.payment.routinemanager.api;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.NoticedItemsView;
import com.tom.payment.routinemanager.service.noticed.NoticedItemService;

import lombok.RequiredArgsConstructor;

/** What Buddy noticed (specs/F021-buddy-shared-context, contracts/noticed-items-api.md). */
@RestController
@RequestMapping("/api/v1/users/{userId}/noticed-items")
@RequiredArgsConstructor
public class NoticedItemController {

    private final CurrentUserGuard userGuard;
    private final NoticedItemService noticedItems;

    @GetMapping
    public NoticedItemsView list(@PathVariable UUID userId) {
        return noticedItems.list(userGuard.requireUser(userId));
    }

    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable UUID userId, @PathVariable UUID itemId) {
        noticedItems.clear(userGuard.requireUser(userId), itemId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearAll(@PathVariable UUID userId) {
        noticedItems.clearAll(userGuard.requireUser(userId));
    }
}
