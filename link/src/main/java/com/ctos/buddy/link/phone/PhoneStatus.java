package com.ctos.buddy.link.phone;

import java.util.Locale;

/** What the telephone is doing, for the screen and the telemetry. */
public final class PhoneStatus {
    public final SipPhone.State state;
    /** The caller while ringing or in a call, the problem when failed, otherwise empty. */
    public final String detail;

    PhoneStatus(SipPhone.State state, String detail) {
        this.state = state;
        this.detail = detail;
    }

    public static PhoneStatus off() {
        return new PhoneStatus(SipPhone.State.OFF, "");
    }

    public boolean isRinging() {
        return state == SipPhone.State.RINGING;
    }

    /** A call placed by the robot, before it is answered. */
    public boolean isDialing() {
        return state == SipPhone.State.DIALING;
    }

    public boolean isInCall() {
        return state == SipPhone.State.IN_CALL;
    }

    /** For example "in call". */
    public String word() {
        return state.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
