package com.ctos.buddy.link;

import java.util.EnumSet;

/**
 * Why the camera or the microphone of the link has to stay closed for now. Several reasons can apply
 * at once, so the end of one must not reopen what another still needs.
 */
public final class Holds {
    public enum Reason { PARKING, PHONE_CALL, FACES }

    private final EnumSet<Reason> reasons = EnumSet.noneOf(Reason.class);

    public synchronized void set(Reason reason, boolean isHeld) {
        if (isHeld) {
            reasons.add(reason);
        } else {
            reasons.remove(reason);
        }
    }

    public synchronized boolean isHeld() {
        return !reasons.isEmpty();
    }

    @Override
    public synchronized String toString() {
        return reasons.toString();
    }
}
