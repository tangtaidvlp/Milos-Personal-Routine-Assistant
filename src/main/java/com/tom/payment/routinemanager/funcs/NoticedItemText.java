package com.tom.payment.routinemanager.funcs;

import com.tom.payment.routinemanager.model.NoticedItem;

/** Fixed, blame-free texts of the noticed items (specs/F021-buddy-shared-context, R7): never written by the model. */
public final class NoticedItemText {

    static final int NAME_MAX = 60;

    private NoticedItemText() {
    }

    public static String repeatedDrop(String name, int dropped, int days) {
        return "\"" + shorten(name) + "\" didn't get done on " + dropped + " of the last " + days
                + " days. A different time or a smaller version might fit better.";
    }

    public static String noPlanDays(int noPlan, int days) {
        return noPlan + " of the last " + days + " days had no plan. Planning a few tasks ahead can make the day feel lighter.";
    }

    /** @param up true when the share of done tasks went up */
    public static String completionChange(boolean up, int lastWeekPercent, int thisWeekPercent) {
        return up
                ? "You got more done this week: " + thisWeekPercent + "% of planned tasks, up from " + lastWeekPercent + "% the week before. Nice progress."
                : "This week " + thisWeekPercent + "% of planned tasks got done, down from " + lastWeekPercent
                        + "% the week before. A lighter plan might help.";
    }

    public static String alwaysDone(String name, int done) {
        return "\"" + shorten(name) + "\" got done every day it was planned (" + done + " of " + done + "). Lovely consistency.";
    }

    public static String buddyUndone() {
        return "I'll ask before changing your plan.";
    }

    private static String shorten(String name) {
        String clean = name == null ? "" : name.strip();
        return clean.length() <= NAME_MAX ? clean : clean.substring(0, NAME_MAX - 1) + "…";
    }

    static {
        // The longest template must fit the column.
        assert repeatedDrop("x".repeat(NAME_MAX), 99, 99).length() <= NoticedItem.TEXT_MAX;
    }
}
