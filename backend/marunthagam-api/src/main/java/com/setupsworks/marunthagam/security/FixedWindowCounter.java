package com.setupsworks.marunthagam.security;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory fixed-window counter shared by the rate-limit filters. Fine for one instance; move the counters to
 * Redis when the API runs on more than one instance (documented in docs/runbooks/api-edge-protection.md).
 */
final class FixedWindowCounter {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private record Window(long startMillis, long windowMillis, int count) {
    }

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    FixedWindowCounter(Clock clock) {
        this.clock = clock;
    }

    /** Counts one hit for {@code key}; returns seconds to wait when over {@code capacity}, else 0. */
    long hit(String key, int capacity, java.time.Duration window) {
        long now = clock.millis();
        long windowMillis = window.toMillis();
        Window current = windows.compute(key, (k, w) ->
                w == null || now - w.startMillis() >= windowMillis
                        ? new Window(now, windowMillis, 1)
                        : new Window(w.startMillis(), windowMillis, w.count() + 1));
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.entrySet().removeIf(e -> now - e.getValue().startMillis() >= e.getValue().windowMillis());
        }
        if (current.count() <= capacity) {
            return 0;
        }
        return Math.max(1, (current.startMillis() + windowMillis - now + 999) / 1000);
    }
}
