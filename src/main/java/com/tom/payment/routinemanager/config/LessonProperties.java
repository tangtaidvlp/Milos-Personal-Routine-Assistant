package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Self lessons settings ({@code app.lessons}, F029).
 *
 * @param maxPerUser how many lessons one user may keep
 */
@ConfigurationProperties("app.lessons")
public record LessonProperties(int maxPerUser) {
}
