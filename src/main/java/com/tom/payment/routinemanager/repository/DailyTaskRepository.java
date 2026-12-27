package com.tom.payment.routinemanager.repository;

import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.funcs.DayTaskRow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface DailyTaskRepository extends JpaRepository<DailyTask, UUID> {

    /** A day's tasks read without the lazy list, so callers need no open session (bug-0005). */
    List<DailyTask> findByDailyRoutine(com.tom.payment.routinemanager.model.DailyRoutine routine);

    /** Linked blocks with their day, in one query (F030). Pass only ids of the caller's own to-dos. */
    @Query("select t from DailyTask t join fetch t.dailyRoutine r join fetch r.user where t.todoId in :todoIds")
    List<DailyTask> findByTodoIdIn(@Param("todoIds") java.util.Collection<UUID> todoIds);

    @Modifying
    @Query("update DailyTask t set t.categoryId = null where t.categoryId = :categoryId")
    void clearCategory(@Param("categoryId") UUID categoryId);

    /** The user's tasks on days in the range, for day outcomes (F020). A date with no row has no plan. */
    @Query("select new com.tom.payment.routinemanager.funcs.DayTaskRow(r.date, t.name, t.completed, t.routineItemId, "
            + "t.durationMinutes, t.categoryId) "
            + "from DailyTask t join t.dailyRoutine r "
            + "where r.user.id = :userId and r.date between :from and :to "
            + "order by r.date, t.startTime, t.name")
    List<DayTaskRow> findDayTaskRows(@Param("userId") UUID userId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
