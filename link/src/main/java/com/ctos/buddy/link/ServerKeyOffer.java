package com.ctos.buddy.link;

/** A server key fetched from the network, waiting for the installer to check it and accept it. */
public final class ServerKeyOffer {
    public final String serverUrl;
    public final String publicKey;
    /** Computed on the robot from the key itself, in the layout the console shows. */
    public final String fingerprint;

    ServerKeyOffer(String serverUrl, String publicKey, String fingerprint) {
        this.serverUrl = serverUrl;
        this.publicKey = publicKey;
        this.fingerprint = fingerprint;
    }
}
