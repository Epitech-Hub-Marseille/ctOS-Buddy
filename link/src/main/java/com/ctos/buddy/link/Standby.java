package com.ctos.buddy.link;

import java.util.function.LongSupplier;

/**
 * Decides what the robot screen shows when nothing happens: the normal screen, then the standby
 * screen, then black. Not thread safe, the screen uses it from the main thread only.
 */
public final class Standby {
    public enum Stage { AWAKE, STANDING_BY, BLACK }

    static final long IDLE_BEFORE_STANDBY_MS = 60_000;
    static final long STANDBY_BEFORE_BLACK_MS = 5 * 60_000;

    private final LongSupplier clock;
    private long lastActivityAt;
    private long idleBeforeStandbyMs = IDLE_BEFORE_STANDBY_MS;

    /** @param clock milliseconds that never jump, unlike the time of day */
    public Standby(LongSupplier clock) {
        this.clock = clock;
        wake();
    }

    /** How long nothing may happen before the standby screen shows. Chosen in the preferences of the app. */
    public void setIdleBeforeStandbyMs(long milliseconds) {
        idleBeforeStandbyMs = Math.max(IDLE_BEFORE_STANDBY_MS / 2, milliseconds);
    }

    /** Somebody or something needs the normal screen: the idle time starts again. */
    public void wake() {
        lastActivityAt = clock.getAsLong();
    }

    /**
     * @param isInUse true while something on the screen must stay visible, such as a remote
     *                override. The idle time only starts once it is over.
     */
    public Stage stage(boolean isInUse) {
        if (isInUse) {
            wake();
        }
        long idleMs = clock.getAsLong() - lastActivityAt;
        if (idleMs < idleBeforeStandbyMs) {
            return Stage.AWAKE;
        }
        boolean isStandbyOver = idleMs >= idleBeforeStandbyMs + STANDBY_BEFORE_BLACK_MS;
        return isStandbyOver ? Stage.BLACK : Stage.STANDING_BY;
    }
}
