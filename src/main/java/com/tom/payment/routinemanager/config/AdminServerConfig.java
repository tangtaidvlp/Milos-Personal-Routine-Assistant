package com.tom.payment.routinemanager.config;

import de.codecentric.boot.admin.server.config.EnableAdminServer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.Assert;

/** Spring Boot Admin server and the basic-auth chain for /admin, actuator and the Swagger UI / API docs, local and prod only. */
@Configuration
@Profile({"local", "prod"})
@EnableAdminServer
public class AdminServerConfig {

    @Bean
    @Order(1) // This is to win the "require authentication for every endpoint in the SecurityConfig.java"
    SecurityFilterChain adminSecurityFilterChain(
            HttpSecurity http,
            @Value("${app.admin.username}") String username,
            @Value("${app.admin.password}") String password) throws Exception {
        Assert.hasText(username, "SBA_USER must not be blank");
        Assert.hasText(password, "SBA_PASSWORD must not be blank");
        return http
                .securityMatcher("/admin", "/admin/**", "/actuator", "/actuator/**",
                        "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/actuator/prometheus", "/actuator/info").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .csrf(c -> c.disable())
                .userDetailsService(new InMemoryUserDetailsManager(
                        User.withUsername(username).password("{noop}" + password).roles("ADMIN").build()))
                .build();
    }
}
