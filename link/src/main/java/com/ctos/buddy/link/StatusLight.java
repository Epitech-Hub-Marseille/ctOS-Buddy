package com.ctos.buddy.link;

/**
 * What the lights of the robot tell people near it: red while somebody is in control, green while it
 * charges, otherwise its own mood. Control wins over charging. Only changes are reported, so a light
 * the operator orders stays until the state of the robot changes.
 */
public final class StatusLight {
    public enum Colour {
        RED, GREEN,
        /** Back to the neutral mood of the robot. */
        NEUTRAL;
    }

    private Colour shown = Colour.NEUTRAL;

    /** The colour to switch to now, or null to leave the lights as they are. */
    public synchronized Colour change(boolean isControlled, boolean isCharging) {
        Colour wanted = isControlled ? Colour.RED : isCharging ? Colour.GREEN : Colour.NEUTRAL;
        if (wanted == shown) {
            return null;
        }
        shown = wanted;
        return wanted;
    }

    /** The robot is out of reach and shows its own lights again, so the next state is shown anew. */
    public synchronized void forget() {
        shown = Colour.NEUTRAL;
    }
}
