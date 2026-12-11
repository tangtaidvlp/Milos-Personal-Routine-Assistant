package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Thresholds of the daily pattern check ({@code app.noticed.*}, F021).
 *
 * @param dropDays               days a routine item is dropped (of the last 7) to be noticed
 * @param noPlanDays             days without a plan (of the last 7)
 * @param completionChangePoints change in done/planned between two weeks, in percentage points
 * @param completionMinTasks     planned tasks each week needs for that comparison
 * @param alwaysDoneDays         days an item was planned and always done
 * @param buddyUndone            times the user undid Buddy's changes (of the last 7 days), counted per event (F025)
 */
@ConfigurationProperties("app.noticed")
public record NoticedProperties(Integer dropDays, Integer noPlanDays, Integer completionChangePoints,
                                Integer completionMinTasks, Integer alwaysDoneDays, Integer buddyUndone) {

    public NoticedProperties {
        dropDays = dropDays == null ? 3 : dropDays;
        noPlanDays = noPlanDays == null ? 2 : noPlanDays;
        completionChangePoints = completionChangePoints == null ? 20 : completionChangePoints;
        completionMinTasks = completionMinTasks == null ? 5 : completionMinTasks;
        alwaysDoneDays = alwaysDoneDays == null ? 5 : alwaysDoneDays;
        buddyUndone = buddyUndone == null ? 3 : buddyUndone;
        if (dropDays < 1 || noPlanDays < 1 || completionChangePoints < 1 || completionMinTasks < 1 || alwaysDoneDays < 1 || buddyUndone < 1) {
            throw new IllegalArgumentException("app.noticed thresholds must be >= 1");
        }
    }
}
