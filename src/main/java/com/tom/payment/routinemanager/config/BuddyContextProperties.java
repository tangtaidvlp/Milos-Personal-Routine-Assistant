package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What goes into Buddy's context ({@code app.buddy.context.*}, F021).
 *
 * @param maxChars       budget for the system text; the optional parts are cut to fit it
 * @param historyDays    days of outcomes and Buddy changes
 * @param reflectionNotes how many of Buddy's latest reflection notes
 * @param buddyChanges   how many of Buddy's own latest changes
 */
@ConfigurationProperties("app.buddy.context")
public record BuddyContextProperties(Integer maxChars, Integer historyDays, Integer reflectionNotes, Integer buddyChanges) {

    public BuddyContextProperties {
        maxChars = maxChars == null ? 12000 : maxChars;
        historyDays = historyDays == null ? 7 : historyDays;
        reflectionNotes = reflectionNotes == null ? 3 : reflectionNotes;
        buddyChanges = buddyChanges == null ? 15 : buddyChanges;
        if (maxChars < 1 || historyDays < 1 || reflectionNotes < 0 || buddyChanges < 0) {
            throw new IllegalArgumentException("app.buddy.context values are out of range");
        }
    }
}
