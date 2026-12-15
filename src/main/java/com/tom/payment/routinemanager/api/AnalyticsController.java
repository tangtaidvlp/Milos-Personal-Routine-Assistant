package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.AnalyticsView;
import com.tom.payment.routinemanager.service.AnalyticsService;

import lombok.RequiredArgsConstructor;

/** Usage analytics (specs/F025-usage-analytics/contracts/analytics-api.md). Read only. */
@RestController
@RequestMapping("/api/v1/users/{userId}/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final CurrentUserGuard userGuard;
    private final AnalyticsService analyticsService;

    @Operation(summary = "Get analytics")
    @GetMapping
    public AnalyticsView analytics(@PathVariable UUID userId, @RequestParam int days) {
        var user = userGuard.requireUser(userId);
        if (days != 7 && days != 30) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be 7 or 30");
        }
        return analyticsService.analytics(user, days);
    }
}
