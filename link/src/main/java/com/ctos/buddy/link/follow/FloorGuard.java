package com.ctos.buddy.link.follow;

/**
 * Notices a drop under the robot. Where each of the seven floor sensors sits is not documented, so no
 * fixed limit is assumed: what they read where following starts is taken for the floor, and any of
 * them reading something else ends it.
 */
public final class FloorGuard {
    /** Change of a floor sensor that counts as no longer the same floor. */
    static final int MIN_TOLERANCE = 30;
    private static final double RELATIVE_TOLERANCE = 0.25;

    private final FloorReading[] floor;

    private FloorGuard(FloorReading[] floor) {
        this.floor = floor;
    }

    /** Null when no sensor gives a usable reading, a robot that cannot see the floor must not drive on its own. */
    public static FloorGuard startingOn(FloorReading[] floor) {
        if (floor == null) {
            return null;
        }
        for (FloorReading reading : floor) {
            if (isUsable(reading)) {
                return new FloorGuard(floor.clone());
            }
        }
        return null;
    }

    public boolean isStillFloor(FloorReading[] now) {
        if (now == null || now.length != floor.length) {
            return false;
        }
        for (int index = 0; index < floor.length; index++) {
            if (isUsable(floor[index]) && !matches(floor[index], now[index])) {
                return false;
            }
        }
        return true;
    }

    private static boolean isUsable(FloorReading reading) {
        return !reading.hasError && !reading.hasAlarm && reading.distance > 0;
    }

    private static boolean matches(FloorReading start, FloorReading now) {
        double tolerance = Math.max(MIN_TOLERANCE, start.distance * RELATIVE_TOLERANCE);
        return isUsable(now) && Math.abs(now.distance - start.distance) <= tolerance;
    }
}
