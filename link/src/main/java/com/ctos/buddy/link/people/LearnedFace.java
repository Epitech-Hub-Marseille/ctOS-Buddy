package com.ctos.buddy.link.people;

/** Result of an enrolment on the robot. */
public final class LearnedFace {
    /** JPEG of the face, for the list in the console. */
    public final byte[] photo;

    public LearnedFace(byte[] photo) {
        this.photo = photo;
    }
}
