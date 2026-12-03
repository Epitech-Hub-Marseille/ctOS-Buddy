package com.ctos.buddy.link.people;

/** The server asks to enrol the person standing in front of the robot, see people.enrol. */
public final class EnrolmentRequest {
    public final String personId;
    public final String name;
    public final String role;
    public final String requestedBy;
    /** Whether the server recognised faces when it asked, which the person is then told before accepting. */
    public final boolean isServerRecognised;

    public EnrolmentRequest(String personId, String name, String role, String requestedBy) {
        this(personId, name, role, requestedBy, false);
    }

    public EnrolmentRequest(String personId, String name, String role, String requestedBy, boolean isServerRecognised) {
        this.personId = personId;
        this.name = name;
        this.role = role;
        this.requestedBy = requestedBy;
        this.isServerRecognised = isServerRecognised;
    }
}
