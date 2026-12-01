package com.tom.payment.routinemanager.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.RequiresPostgres;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Connection: PostgreSQL row lock + unique constraints for day plans (B017). Loads sent at the
 * same moment (two tabs, a double fetch) never create a second daily routine for a (user, date)
 * or a second default routine for a (user, type). Runs with -PtestDb=postgres.
 */
@RequiresPostgres
class DayPlanCreateLockingIntegrationTest extends BaseComponentTest {

    private static final int LOADS = 8;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DefaultRoutineRepository defaultRoutineRepository;

    @Test
    void concurrentOpensOfTodayCreateOneDailyRoutine() throws Exception {
        TestUser user = newUser("day-lock");
        String today = clock.today().toString();

        List<Integer> statuses = race(() -> mvc.perform(as(user,
                get("/api/routine-manager/daily-routine/" + user.id()).param("date", today)))
                .andReturn().getResponse().getStatus());

        assertAllOk(statuses);
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from daily_routine where user_id = ? and date = ?::date",
                Integer.class, user.id(), today));
    }

    @Test
    void concurrentWeekendLoadsCreateOneWeekendRoutine() throws Exception {
        TestUser user = newUser("weekend-lock");
        defaultRoutineRepository.findByUserAndRoutineType(
                        userRepository.findById(user.id()).orElseThrow(), DefaultRoutine.RoutineTypeEnum.WEEKEND)
                .ifPresent(defaultRoutineRepository::delete);

        List<Integer> statuses = race(() -> mvc.perform(as(user,
                get("/api/v1/default-routine/users/" + user.id()).param("type", "WEEKEND")))
                .andReturn().getResponse().getStatus());

        assertAllOk(statuses);
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from default_routine where user_id = ? and routine_type = 'WEEKEND'",
                Integer.class, user.id()));
    }

    private static void assertAllOk(List<Integer> statuses) {
        assertEquals(List.of(), statuses.stream().filter(status -> status != 200).toList(), "statuses " + statuses);
    }

    private List<Integer> race(Callable<Integer> load) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(LOADS);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < LOADS; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return load.call();
                }));
            }
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        } finally {
            pool.shutdownNow();
        }
        return statuses;
    }
}
