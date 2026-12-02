package com.ctos.buddy.link;

/** Any handshake or channel failure. The message is for logs only, never sent to the peer. */
public class HandshakeException extends Exception {
    public HandshakeException(String message) {
        super(message);
    }

    public HandshakeException(String message, Throwable cause) {
        super(message, cause);
    }
}
