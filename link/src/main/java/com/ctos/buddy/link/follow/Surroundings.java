package com.ctos.buddy.link.follow;

/** What the robot's own sensors read at one moment. */
public final class Surroundings {
    /** Distances of the front sensors in millimetres, 0 when nothing is in range. Null when one is unreadable. */
    final int[] frontMm;
    /** Readings of the floor sensors. Null when they cannot be read. */
    final FloorReading[] floor;
    /** Somebody touches the top of the head. */
    final boolean isHeadTouched;

    public Surroundings(int[] frontMm, FloorReading[] floor, boolean isHeadTouched) {
        this.frontMm = frontMm;
        this.floor = floor;
        this.isHeadTouched = isHeadTouched;
    }

    /** The closest thing ahead in millimetres, or Integer.MAX_VALUE when nothing is in range. */
    int closestAheadMm() {
        int closest = Integer.MAX_VALUE;
        for (int distance : frontMm) {
            if (distance > 0) {
                closest = Math.min(closest, distance);
            }
        }
        return closest;
    }
}
