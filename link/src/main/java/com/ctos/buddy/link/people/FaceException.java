package com.ctos.buddy.link.people;

/** The camera or the face database could not do what was asked. The message is shown to people. */
public class FaceException extends Exception {
    public FaceException(String message) {
        super(message);
    }
}
