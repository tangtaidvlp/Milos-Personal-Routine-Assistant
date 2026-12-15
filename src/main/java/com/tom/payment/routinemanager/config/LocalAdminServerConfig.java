package com.tom.payment.routinemanager.config;

import de.codecentric.boot.admin.server.config.EnableAdminServer;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Spring Boot Admin server, local profile only. */
@Configuration
@Profile("local")
@EnableAdminServer
public class LocalAdminServerConfig {
}
