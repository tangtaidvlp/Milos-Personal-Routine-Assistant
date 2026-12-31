package com.tom.payment.routinemanager.support;

import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Beans every component test shares (one Spring context per run). */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupportConfig {

    /** Replaces the system clock from ClockConfig. */
    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock();
    }

    /** Stands in for SMTP: keeps what would be sent. */
    @Bean
    @Primary
    RecordingMailSender testMailSender() {
        return new RecordingMailSender();
    }

    /**
     * Each request comes from its own client address, so the per-address limits (B021), kept at their real
     * values, don't add up across tests. A test of those limits sets one address itself.
     */
    @Bean
    MockMvcBuilderCustomizer distinctClientAddresses() {
        AtomicInteger requests = new AtomicInteger();
        return builder -> builder.defaultRequest(MockMvcRequestBuilders.get("/").with(request -> {
            int n = requests.incrementAndGet();
            request.setRemoteAddr("10." + (n >> 16 & 255) + "." + (n >> 8 & 255) + "." + (n & 255));
            return request;
        }));
    }

    /**
     * Runs @Async work (chat compaction and verification emails after commit) on the calling thread, so
     * it has finished when the request returns. Safe because
     * ChatCompactionService.compactIfDue uses its own REQUIRES_NEW transaction.
     */
    @Bean(name = "taskExecutor")
    TaskExecutor taskExecutor() {
        return new SyncTaskExecutor();
    }

    /** Production-type database for -PtestDb=postgres. Started once per run. */
    @TestConfiguration(proxyBeanMethods = false)
    @Profile("test-postgres")
    static class Postgres {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
        }
    }
}
