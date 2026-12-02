package com.ctos.buddy.link;

/** Who is driving the robot right now, as announced by the server in session.controller. */
public final class ControllerInfo {
    public final boolean active;
    public final String userName;
    public final String role;

    public ControllerInfo(boolean active, String userName, String role) {
        this.active = active;
        this.userName = userName;
        this.role = role;
    }

    public static ControllerInfo none() {
        return new ControllerInfo(false, "", "");
    }
}
