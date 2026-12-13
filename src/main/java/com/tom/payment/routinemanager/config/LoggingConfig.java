package com.tom.payment.routinemanager.config;

import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.boot.task.ThreadPoolTaskSchedulerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;

/** Carries the correlation id onto @Async and scheduled threads (T007). */
@Configuration(proxyBeanMethods = false)
public class LoggingConfig {

    /** Copies the caller's MDC into the @Async task (Boot applies this bean to its executor). */
    @Bean
    public TaskDecorator mdcTaskDecorator() {
        return task -> {
            Map<String, String> context = MDC.getCopyOfContextMap();
            return () -> {
                if (context != null) {
                    MDC.setContextMap(context);
                }
                try {
                    task.run();
                } finally {
                    MDC.clear();
                }
            };
        };
    }

    // Boot also applies the TaskDecorator bean to the scheduler, and a cron job reschedules from inside its
    // previous run, so copying MDC would reuse the old run's id; customizers run after it, so this overrides it.
    @Bean
    public ThreadPoolTaskSchedulerCustomizer jobIdSchedulerCustomizer() {
        return scheduler -> scheduler.setTaskDecorator(task -> () -> {
            MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "job-" + UUID.randomUUID());
            try {
                task.run();
            } finally {
                MDC.clear();
            }
        });
    }
}
