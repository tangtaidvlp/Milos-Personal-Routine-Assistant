package com.tom.payment.routinemanager.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import com.tom.payment.routinemanager.config.CorrelationIdFilter;
import com.tom.payment.routinemanager.config.LoggingConfig;

class LoggingConfigTest {

    private static final String KEY = CorrelationIdFilter.MDC_CORRELATION_ID;

    @Test
    void asyncDecoratorCopiesCallerMdcIntoTaskAndClearsAfter() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        MDC.put(KEY, "req-1");
        Runnable decorated = new LoggingConfig().mdcTaskDecorator().decorate(() -> seen.set(MDC.get(KEY)));
        MDC.clear();

        Thread worker = new Thread(decorated);
        worker.start();
        worker.join();

        assertThat(seen.get()).isEqualTo("req-1");
        assertThat(MDC.get(KEY)).isNull();
    }

    @Test
    void schedulerDecoratorGivesEachRunAFreshJobIdAndClearsAfter() {
        AtomicReference<TaskDecorator> decorator = new AtomicReference<>();
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler() {
            @Override
            public void setTaskDecorator(TaskDecorator taskDecorator) {
                decorator.set(taskDecorator);
            }
        };
        new LoggingConfig().jobIdSchedulerCustomizer().customize(scheduler);

        List<String> ids = new ArrayList<>();
        Runnable job = () -> ids.add(MDC.get(KEY));
        decorator.get().decorate(job).run();
        decorator.get().decorate(job).run();

        assertThat(ids).hasSize(2).allMatch(id -> id.startsWith("job-"));
        assertThat(ids.get(0)).isNotEqualTo(ids.get(1));
        assertThat(MDC.get(KEY)).isNull();
    }
}
