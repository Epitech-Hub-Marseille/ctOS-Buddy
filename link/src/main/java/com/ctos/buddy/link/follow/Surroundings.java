package com.ctos.buddy.link.follow;

/** What the sensors following relies on read at one moment. */
public final class Surroundings {
    /** Readings of the floor sensors. Null when they cannot be read. */
    final FloorReading[] floor;
    /** Somebody touches the top of the head. */
    final boolean isHeadTouched;

    public Surroundings(FloorReading[] floor, boolean isHeadTouched) {
        this.floor = floor;
        this.isHeadTouched = isHeadTouched;
    }
}
