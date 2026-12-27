package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * To-do list settings ({@code app.todos}, F030).
 *
 * @param maxOpen how many open to-dos one user may have
 */
@ConfigurationProperties("app.todos")
public record TodoProperties(int maxOpen) {
}
