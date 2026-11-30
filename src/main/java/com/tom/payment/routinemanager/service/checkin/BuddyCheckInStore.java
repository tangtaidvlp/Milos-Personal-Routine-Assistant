package com.tom.payment.routinemanager.service.checkin;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.config.CheckInProperties;
import com.tom.payment.routinemanager.model.BuddyCheckIn;
import com.tom.payment.routinemanager.model.CheckInStatus;
import com.tom.payment.routinemanager.repository.BuddyCheckInRepository;

import lombok.RequiredArgsConstructor;

/**
 * The check-in row of a user's day (F023, data-model §1): the claim that makes one request the only one
 * to call the AI, the visit record and the state. Every method is its own short transaction.
 */
@Service
@RequiredArgsConstructor
public class BuddyCheckInStore {

    private final BuddyCheckInRepository repository;
    private final CheckInProperties properties;
    private final Clock clock;

    /** The day of the user's newest visit before {@code today}. */
    public Optional<LocalDate> lastVisit(UUID userId, LocalDate today) {
        return repository.findFirstByUserIdAndDayLessThanOrderByDayDesc(userId, today).map(BuddyCheckIn::getDay);
    }

    /**
     * Claims the day: inserts it as PENDING, or takes over a failed or abandoned one while attempts are left.
     * True for exactly one of any number of concurrent callers.
     */
    public boolean claim(UUID userId, LocalDate day) {
        if (repository.findByUserIdAndDay(userId, day).isPresent()) {
            return reclaim(userId, day);
        }
        try {
            repository.saveAndFlush(new BuddyCheckIn(userId, day, CheckInStatus.PENDING, 1, clock.instant()));
            return true;
        } catch (DataIntegrityViolationException exists) {
            return reclaim(userId, day); // another request inserted it first
        }
    }

    private boolean reclaim(UUID userId, LocalDate day) {
        return repository.reclaim(userId, day, clock.instant(),
                clock.instant().minus(properties.claimTimeout()), properties.maxAttempts()) == 1;
    }

    /** Records the visit of a user who switched the check-in off. */
    public void skip(UUID userId, LocalDate day) {
        if (repository.findByUserIdAndDay(userId, day).isPresent()) {
            return;
        }
        try {
            repository.saveAndFlush(new BuddyCheckIn(userId, day, CheckInStatus.SKIPPED, 0, clock.instant()));
        } catch (DataIntegrityViolationException exists) {
            // The day already has a row: keep it.
        }
    }

    public void markFailed(UUID userId, LocalDate day) {
        repository.setStatus(userId, day, CheckInStatus.FAILED);
    }

    /** Joins the caller's transaction, so it commits with the message. */
    public void markPosted(UUID userId, LocalDate day) {
        repository.setStatus(userId, day, CheckInStatus.POSTED);
    }
}
