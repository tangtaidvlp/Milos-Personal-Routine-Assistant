package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.service.SlidingWindow;
import com.tom.payment.routinemanager.support.MutableClock;

/** Rule: calls are counted per key over the last window, and idle keys don't stay in memory (B021). */
class SlidingWindowTest {

    private final MutableClock clock = new MutableClock();
    private final SlidingWindow<String> window = new SlidingWindow<>(clock, Duration.ofMinutes(15));

    @Test
    void refusesOverTheMaximumUntilTheOldestCallLeavesTheWindow() {
        assertTrue(window.tryAdd("a", 2));
        clock.advance(Duration.ofMinutes(10));
        assertTrue(window.tryAdd("a", 2));
        assertFalse(window.tryAdd("a", 2));
        assertTrue(window.tryAdd("b", 2));

        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        assertTrue(window.tryAdd("a", 2)); // the refused call was not counted
        assertFalse(window.tryAdd("a", 2));
    }

    @Test
    void countsAShorterPartOfTheWindow() {
        window.add("a");
        clock.advance(Duration.ofMinutes(2));
        window.add("a");

        assertEquals(2, window.count("a"));
        assertEquals(1, window.count("a", Duration.ofMinutes(2))); // exactly that old is out
        assertEquals(0, window.count("unknown"));
    }

    @Test
    void keysWithOnlyExpiredCallsAreDroppedOnceThereAreMany() {
        for (int i = 0; i < SlidingWindow.SWEEP_ABOVE; i++) {
            window.add("old-" + i);
        }
        clock.advance(Duration.ofMinutes(16));
        window.add("new");

        assertEquals(1, window.keys());
    }
}
