package com.ctos.buddy.link.sound;

import java.util.HashMap;
import java.util.Map;

/** Keeps a sound from being repeated too soon, so that something flapping does not turn into noise. */
public final class QuietTimes {
    private final Map<String, Long> askedAt = new HashMap<>();

    /**
     * Whether the sound for this occasion may play. Asking counts even when refused, so what keeps
     * happening stays silent until it has paused for the whole quiet time.
     */
    public synchronized boolean allows(String occasion, long quietMs, long now) {
        Long before = askedAt.put(occasion, now);
        return before == null || now - before >= quietMs;
    }
}
