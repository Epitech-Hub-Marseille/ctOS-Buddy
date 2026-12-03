package com.ctos.buddy.link.follow;

/** One of the seven sensors that look at the floor. */
public final class FloorReading {
    final int distance;
    final boolean hasAlarm;
    final boolean hasError;

    public FloorReading(int distance, boolean hasAlarm, boolean hasError) {
        this.distance = distance;
        this.hasAlarm = hasAlarm;
        this.hasError = hasError;
    }

    /** For telemetry: the distance, "!" appended on an alarm, "x" on an error. */
    public String describe() {
        if (hasError) {
            return "x";
        }
        return hasAlarm ? distance + "!" : Integer.toString(distance);
    }
}
