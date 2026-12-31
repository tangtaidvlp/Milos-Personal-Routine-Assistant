package com.tom.payment.routinemanager.repository;

import com.tom.payment.routinemanager.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    /** The id only, so that {@link #findLockedById} then reads the row fresh, after the lock. */
    @Query("select u.id from User u where u.email = :email")
    Optional<UUID> findIdByEmail(@Param("email") String email);

    @Query("select distinct u.timeZone from User u where u.timeZone is not null")
    List<String> findDistinctTimeZones();

    /** Users in this zone without a daily routine on {@code date} (the plan sweep, F020). */
    @Query("select u from User u where u.timeZone = :zone and u.onboardCompleted = true and not exists "
            + "(select 1 from DailyRoutine r where r.user = u and r.date = :date)")
    List<User> findWithoutRoutineInZone(@Param("zone") String zone, @Param("date") LocalDate date);

    /** Same for users whose zone was never received (server zone). */
    @Query("select u from User u where u.timeZone is null and u.onboardCompleted = true and not exists "
            + "(select 1 from DailyRoutine r where r.user = u and r.date = :date)")
    List<User> findWithoutRoutineAndZone(@Param("date") LocalDate date);

    /** Users in this zone whose pattern check (F021) hasn't run for local {@code today}. */
    @Query("select u from User u where u.timeZone = :zone and (u.noticedCheckedOn is null or u.noticedCheckedOn < :today)")
    List<User> findToCheckInZone(@Param("zone") String zone, @Param("today") LocalDate today);

    /** Same for users whose zone was never received (server zone). */
    @Query("select u from User u where u.timeZone is null and (u.noticedCheckedOn is null or u.noticedCheckedOn < :today)")
    List<User> findToCheckWithoutZone(@Param("today") LocalDate today);

    /** Row lock that serialises per-user limits, e.g. at most 3 personal goals (F013 research R2). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findLockedById(@Param("id") UUID id);
}
