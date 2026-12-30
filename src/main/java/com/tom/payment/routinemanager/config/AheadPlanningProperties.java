package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How far ahead a day can be planned ({@code app.ahead-planning.days}, F028).
 *
 * @param days a missing day later than today + this many days can't be created
 */
@ConfigurationProperties("app.ahead-planning")
public record AheadPlanningProperties(int days) {
}
