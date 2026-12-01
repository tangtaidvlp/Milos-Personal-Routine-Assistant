package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.funcs.UserZoneRules;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** The user's time zone and "today" in it (specs/F020-activity-history). Every date rule asks here, not the clock. */
@Service
@RequiredArgsConstructor
public class UserTimeService {

    private final UserRepository userRepository;
    private final Clock clock;

    public ZoneId zone(User user) {
        return UserZoneRules.zoneOf(user.getTimeZone(), clock.getZone());
    }

    public LocalDate today(User user) {
        return UserZoneRules.today(clock, user.getTimeZone());
    }

    public LocalDate today(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return today(user);
    }

    /** Stores the device zone; writes only when it changed. 400 when it isn't a known zone. */
    @Transactional
    public void updateTimeZone(User user, String timeZone) {
        ZoneId zone = UserZoneRules.parse(timeZone)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown time zone"));
        if (!zone.getId().equals(user.getTimeZone())) {
            user.setTimeZone(zone.getId());
            userRepository.save(user);
        }
    }
}
