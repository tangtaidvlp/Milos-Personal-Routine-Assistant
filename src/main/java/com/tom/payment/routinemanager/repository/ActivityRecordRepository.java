package com.tom.payment.routinemanager.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.ActivityRecord;

public interface ActivityRecordRepository extends JpaRepository<ActivityRecord, UUID> {

    /** Bulk delete for the retention job; returns how many rows went. */
    @Modifying
    @Query("delete from ActivityRecord r where r.occurredAt < :cutoff")
    int deleteByOccurredAtBefore(@Param("cutoff") Instant cutoff);

    /** One actor's latest changes since {@code since}, newest first (F021: Buddy's own changes). */
    List<ActivityRecord> findByUserIdAndActorAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
            UUID userId, ActivityActor actor, Instant since, Limit limit);
}
