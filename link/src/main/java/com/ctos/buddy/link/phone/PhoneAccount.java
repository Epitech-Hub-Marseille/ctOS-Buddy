package com.ctos.buddy.link.phone;

/** The SIP account the server sends in phone.configure. Kept in memory only. */
public final class PhoneAccount {
    public final String server;
    public final int port;
    public final String username;
    final String password;
    public final int answerAfterSeconds;

    public PhoneAccount(String server, int port, String username, String password, int answerAfterSeconds) {
        this.server = server;
        this.port = port;
        this.username = username;
        this.password = password;
        this.answerAfterSeconds = answerAfterSeconds;
    }
}
