package com.ctos.buddy.link;

/** Who is driving the robot right now, as announced by the server in session.controller. */
public final class ControllerInfo {
    public final boolean active;
    public final String userName;
    public final String role;
    /** An AI agent: the robot shows a pin and keeps quiet instead of announcing a takeover. */
    public final boolean isAgent;

    public ControllerInfo(boolean active, String userName, String role) {
        this(active, userName, role, false);
    }

    public ControllerInfo(boolean active, String userName, String role, boolean isAgent) {
        this.active = active;
        this.userName = userName;
        this.role = role;
        this.isAgent = isAgent;
    }

    /** A person is in control, which the robot makes known with its screen, sound and light. */
    public boolean isPersonInControl() {
        return active && !isAgent;
    }

    public static ControllerInfo none() {
        return new ControllerInfo(false, "", "");
    }
}
