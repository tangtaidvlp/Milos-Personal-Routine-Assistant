package com.tom.payment.routinemanager.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;

public interface AppEventRepository extends JpaRepository<AppEvent, UUID> {

    /** For the 30-minute rule on {@code APP_OPENED}. */
    boolean existsByUserIdAndKindAndOccurredAtAfter(UUID userId, AppEventKind kind, Instant after);

    List<AppEvent> findByUserIdAndOccurredAtGreaterThanEqual(UUID userId, Instant since);

    List<AppEvent> findByUserIdAndKindAndOccurredAtGreaterThanEqual(UUID userId, AppEventKind kind, Instant since);

    /** The local days the user opened the app, for analytics "app use". */
    @Query("select count(distinct e.localDate) from AppEvent e where e.userId = :userId "
            + "and e.kind = com.tom.payment.routinemanager.model.AppEventKind.APP_OPENED "
            + "and e.localDate between :from and :to")
    int countAppOpenedDays(@Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Bulk delete for the retention job; returns how many rows went. */
    @Modifying
    @Query("delete from AppEvent e where e.occurredAt < :cutoff")
    int deleteByOccurredAtBefore(@Param("cutoff") Instant cutoff);
}
