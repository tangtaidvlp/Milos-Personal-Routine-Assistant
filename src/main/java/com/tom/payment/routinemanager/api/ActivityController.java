package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.service.activity.ActivityHistoryService;

import lombok.RequiredArgsConstructor;

/** Plan history (specs/F020-activity-history/contracts/activity-days-api.md). Read only. */
@RestController
@RequestMapping("/api/v1/users/{userId}/activity")
@RequiredArgsConstructor
public class ActivityController {

    private final CurrentUserGuard userGuard;
    private final ActivityHistoryService historyService;

    @Operation(summary = "List day outcomes")
    @GetMapping("/days")
    public DayOutcomesView days(
            @PathVariable UUID userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return historyService.dayOutcomes(userGuard.requireUser(userId), from, to);
    }
}
