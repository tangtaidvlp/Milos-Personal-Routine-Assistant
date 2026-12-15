package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.AppEventRequest;
import com.tom.payment.routinemanager.service.AppEventService;

import lombok.RequiredArgsConstructor;

/** Usage events (specs/F025-usage-analytics/contracts/events-api.md). */
@RestController
@RequestMapping("/api/v1/users/{userId}/events")
@RequiredArgsConstructor
public class AppEventController {

    private final CurrentUserGuard userGuard;
    private final AppEventService eventService;

    @Operation(summary = "Record app event")
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void record(@PathVariable UUID userId, @RequestBody AppEventRequest request) {
        var user = userGuard.requireUser(userId);
        if (request.kind() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "kind is required");
        }
        eventService.record(user, request.kind());
    }
}
