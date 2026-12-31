package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** Call times per key over a sliding window, in memory (one backend instance). */
public class SlidingWindow<K> {

    /** Above this many keys, those with only expired calls are dropped. */
    public static final int SWEEP_ABOVE = 10_000;

    private final Clock clock;
    private final Duration window;
    private final Map<K, Deque<Instant>> calls = new HashMap<>();
    private int sweepAbove = SWEEP_ABOVE;

    public SlidingWindow(Clock clock, Duration window) {
        this.clock = clock;
        this.window = window;
    }

    /** Records the call unless the key already has {@code max} calls in the window. */
    public synchronized boolean tryAdd(K key, int max) {
        if (count(key) >= max) {
            return false;
        }
        add(key);
        return true;
    }

    public synchronized void add(K key) {
        calls.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(clock.instant());
        // shortcut: keys with live calls are never evicted, so a flood of distinct keys grows the map
        // until they expire; cap or move to a shared store if that happens.
        if (calls.size() > sweepAbove) {
            Instant start = clock.instant().minus(window);
            calls.values().removeIf(times -> times.peekLast().isBefore(start));
            sweepAbove = Math.max(SWEEP_ABOVE, calls.size() * 2); // not on every call while all are live
        }
    }

    /** Calls of this key in the window. */
    public synchronized int count(K key) {
        Deque<Instant> times = calls.get(key);
        if (times == null) {
            return 0;
        }
        Instant start = clock.instant().minus(window);
        while (!times.isEmpty() && times.peekFirst().isBefore(start)) {
            times.pollFirst();
        }
        return times.size();
    }

    /** Calls of this key newer than {@code recent}, a shorter part of the window. */
    public synchronized long count(K key, Duration recent) {
        Instant start = clock.instant().minus(recent);
        return calls.getOrDefault(key, new ArrayDeque<>()).stream().filter(t -> t.isAfter(start)).count();
    }

    /** How many keys are held. */
    public synchronized int keys() {
        return calls.size();
    }
}
