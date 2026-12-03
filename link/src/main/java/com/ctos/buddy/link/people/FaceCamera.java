package com.ctos.buddy.link.people;

/** The camera as an enrolment uses it. Calls block. */
public interface FaceCamera {
    /** Takes one look, shows it on the robot screen and tells whether the face in it can be saved. */
    FaceFraming look() throws FaceException;

    /** JPEG of the face seen by the last look. */
    byte[] photograph() throws FaceException;

    /** Adds the face seen by the last look to the database. A label can hold several pictures. */
    void save(String label) throws FaceException;

    /** JPEG of the whole camera picture, for the server to learn the face from. Null when there is none. */
    byte[] wholePicture();

    void pause(long milliseconds) throws FaceException;

    /** Milliseconds of a clock that only goes forward. */
    long now();
}
