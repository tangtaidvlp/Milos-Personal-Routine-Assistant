package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.AheadPlanningProperties;
import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.dto.AppConfigView;

import lombok.RequiredArgsConstructor;

/** App-wide settings for the frontend (F024). Signed-in users only, like every /api/v1 path. */
@RestController
@RequestMapping("/api/v1/app-config")
@RequiredArgsConstructor
public class AppConfigController {

    private final ReflectionProperties reflection;
    private final AheadPlanningProperties aheadPlanning;

    @Operation(summary = "Get app config")
    @GetMapping
    public AppConfigView get() {
        return new AppConfigView(reflection.enabled(), aheadPlanning.days());
    }
}
