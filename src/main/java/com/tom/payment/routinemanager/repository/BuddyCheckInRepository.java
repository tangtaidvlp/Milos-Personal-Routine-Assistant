package com.tom.payment.routinemanager.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.model.BuddyCheckIn;
import com.tom.payment.routinemanager.model.CheckInStatus;

public interface BuddyCheckInRepository extends JpaRepository<BuddyCheckIn, UUID> {

    Optional<BuddyCheckIn> findByUserIdAndDay(UUID userId, LocalDate day);

    Optional<BuddyCheckIn> findFirstByUserIdAndDayLessThanOrderByDayDesc(UUID userId, LocalDate day);

    /**
     * Takes over a FAILED row, or a PENDING one whose claim is older than {@code staleBefore}, while
     * attempts are left. One atomic statement; returns 1 for the one caller that got it.
     */
    @Transactional
    @Modifying
    @Query("""
            update BuddyCheckIn c set c.status = com.tom.payment.routinemanager.model.CheckInStatus.PENDING,
                   c.attempts = c.attempts + 1, c.claimedAt = :now
            where c.userId = :userId and c.day = :day and c.attempts < :maxAttempts
              and (c.status = com.tom.payment.routinemanager.model.CheckInStatus.FAILED
                   or (c.status = com.tom.payment.routinemanager.model.CheckInStatus.PENDING and c.claimedAt < :staleBefore))
            """)
    int reclaim(@Param("userId") UUID userId, @Param("day") LocalDate day, @Param("now") Instant now,
                @Param("staleBefore") Instant staleBefore, @Param("maxAttempts") int maxAttempts);

    @Transactional
    @Modifying
    @Query("update BuddyCheckIn c set c.status = :status where c.userId = :userId and c.day = :day")
    int setStatus(@Param("userId") UUID userId, @Param("day") LocalDate day, @Param("status") CheckInStatus status);
}
