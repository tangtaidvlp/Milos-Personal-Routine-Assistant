package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.CheckInRequest;
import com.tom.payment.routinemanager.dto.CheckInResponse;
import com.tom.payment.routinemanager.funcs.TimeOfDay;
import com.tom.payment.routinemanager.service.checkin.MorningCheckInService;

import lombok.RequiredArgsConstructor;

/** Buddy's morning check-in (F023): the app calls it on the first view of a local day; it posts at most one per day. */
@RestController
@RequestMapping("/api/v1/users/{userId}/buddy/check-in")
@RequiredArgsConstructor
public class BuddyCheckInController {

    private final CurrentUserGuard userGuard;
    private final MorningCheckInService checkIn;

    @Operation(summary = "Check in with Buddy")
    @PostMapping
    public CheckInResponse checkIn(@PathVariable UUID userId, @RequestBody(required = false) CheckInRequest request) {
        var user = userGuard.requireUser(userId);
        String localTime = request == null ? null : request.localTime();
        return checkIn.run(user, TimeOfDay.parse(localTime).orElse(null));
    }
}
