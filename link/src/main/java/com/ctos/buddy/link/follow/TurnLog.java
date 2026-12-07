package com.ctos.buddy.link.follow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * How far the robot has turned over the last seconds, worked out from the speeds it was given. A
 * picture is seen some time after it was taken, and what was turned in between must not be turned
 * again. Positive is to the left.
 */
final class TurnLog {
    /** Longer than a look at a picture takes. */
    private static final long KEPT_MS = 5_000;

    private final Deque<Entry> entries = new ArrayDeque<>();

    TurnLog(long startedAt) {
        entries.add(new Entry(startedAt, 0));
    }

    void add(long time, double turnedDegrees) {
        entries.add(new Entry(time, entries.getLast().heading + turnedDegrees));
        while (entries.size() > 1 && time - entries.getFirst().time > KEPT_MS) {
            entries.removeFirst();
        }
    }

    double latest() {
        return entries.getLast().heading;
    }

    /** The heading at that time, between two entries in proportion. */
    double headingAt(long time) {
        Entry later = null;
        for (Iterator<Entry> newestFirst = entries.descendingIterator(); newestFirst.hasNext();) {
            Entry entry = newestFirst.next();
            if (entry.time <= time) {
                if (later == null) {
                    return entry.heading;
                }
                double part = (time - entry.time) / (double) (later.time - entry.time);
                return entry.heading + part * (later.heading - entry.heading);
            }
            later = entry;
        }
        return entries.getFirst().heading;
    }

    private static final class Entry {
        private final long time;
        private final double heading;

        Entry(long time, double heading) {
            this.time = time;
            this.heading = heading;
        }
    }
}
