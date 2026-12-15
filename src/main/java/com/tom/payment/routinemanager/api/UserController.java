package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.OnboardingStatusView;
import com.tom.payment.routinemanager.service.UserService;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final CurrentUserGuard userGuard;

    public UserController(UserService userService, CurrentUserGuard userGuard) {
        this.userService = userService;
        this.userGuard = userGuard;
    }

    @Operation(summary = "Complete onboarding")
    @PostMapping("/{userId}/onboarding/complete")
    public ResponseEntity<OnboardingStatusView> markOnboardingCompleted(@PathVariable UUID userId) {
        userGuard.requireUser(userId);
        return ResponseEntity.ok(new OnboardingStatusView(userService.markOnboardingCompleted(userId).isOnboardCompleted()));
    }

    @Operation(summary = "Get onboarding status")
    @GetMapping("/{userId}/onboarding/complete")
    public ResponseEntity<OnboardingStatusView> getUserData(@PathVariable UUID userId) {
        return ResponseEntity.ok(new OnboardingStatusView(userGuard.requireUser(userId).isOnboardCompleted()));
    }
}
