package com.tom.payment.routinemanager.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.RequiresPostgres;

/**
 * Connection: PostgreSQL constraints from B018. The unique email turns parallel sign-ups with one
 * email into one account and refusals (409, or 429 for a loser that saw the unverified account); a user_id must exist in users; a task needs its routine.
 * Runs with -PtestDb=postgres.
 */
@RequiresPostgres
class SchemaIntegrityIntegrationTest extends BaseComponentTest {

    private static final int TABS = 6;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void concurrentSignUpsWithOneEmailCreateOneAccount() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@example.test";
        String payload = body(Map.of("email", email, "username", "dup", "password", PASSWORD));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(TABS);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < TABS; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    ResultActions response = mvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON).content(payload));
                    int status = response.andReturn().getResponse().getStatus();
                    if (status == 409 || status == 429) {
                        response.andExpect(error(HttpStatus.valueOf(status)));
                    }
                    return status;
                }));
            }
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, statuses.stream().filter(status -> status == 201).count(), "statuses " + statuses);
        assertEquals(TABS - 1, statuses.stream().filter(status -> status == 409 || status == 429).count(), "statuses " + statuses);
        assertEquals(1, jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, email));
    }

    @Test
    void rowForMissingUserIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "insert into activity_record (id, user_id, plan_date, kind, actor, occurred_at) values (?, ?, ?, 'ADDED', 'USER', ?)",
                UUID.randomUUID(), UUID.randomUUID(), Date.valueOf(LocalDate.now()), Timestamp.from(Instant.now())));
    }

    @Test
    void taskWithoutRoutineIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "insert into daily_task (id, name, completed, overlay, duration_minutes) values (?, 'orphan', false, false, 30)",
                UUID.randomUUID()));
    }
}
