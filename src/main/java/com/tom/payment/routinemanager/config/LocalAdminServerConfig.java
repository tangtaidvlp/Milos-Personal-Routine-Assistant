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
import org.springframework.security.web.SecurityFilterChain;

/** Spring Boot Admin server and its basic-auth chain, local profile only. */
@Configuration
@Profile("local")
@EnableAdminServer
public class LocalAdminServerConfig {

    @Bean
    @Order(1)
    SecurityFilterChain adminSecurityFilterChain(
            HttpSecurity http,
            @Value("${app.admin.username}") String username,
            @Value("${app.admin.password}") String password) throws Exception {
        return http
                .securityMatcher("/admin", "/admin/**")
                .authorizeHttpRequests(a -> a.anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .csrf(c -> c.disable())
                .userDetailsService(new InMemoryUserDetailsManager(
                        User.withUsername(username).password("{noop}" + password).roles("ADMIN").build()))
                .build();
    }
}
