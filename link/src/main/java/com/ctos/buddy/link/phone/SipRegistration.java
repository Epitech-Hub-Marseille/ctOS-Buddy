package com.ctos.buddy.link.phone;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Keeps the extension registered, so that the server knows where to send calls. Runs on the phone thread. */
final class SipRegistration {
    interface Listener {
        void onRegistered();

        void onRegistrationFailed(String problem);
    }

    private static final int REGISTRATION_SECONDS = 120;
    private static final int SHORTEST_SECONDS = 10;
    private static final long RETRY_SILENT_SECONDS = 30;
    /** Long, so that a wrong password does not get the robot banned by the server. */
    private static final long RETRY_REFUSED_SECONDS = 300;

    private final PhoneAccount account;
    private final SipSocket socket;
    private final ScheduledExecutorService thread;
    private final Listener listener;
    private final String callId;
    private final String tag;
    private int sequence;
    private SipMessage pending;
    private boolean hasSentCredentials;
    private ScheduledFuture<?> timer;

    SipRegistration(PhoneAccount account, SipSocket socket, ScheduledExecutorService thread, Listener listener) {
        this.account = account;
        this.socket = socket;
        this.thread = thread;
        this.listener = listener;
        callId = socket.token() + socket.token();
        tag = socket.token();
    }

    void start() {
        cancel();
        hasSentCredentials = false;
        pending = register(REGISTRATION_SECONDS);
        repeat(SipTiming.FIRST_RESEND_MS, 0);
    }

    /** Removes the registration, best effort: nobody waits for the answer. */
    void remove() {
        cancel();
        pending = null;
        socket.send(register(0));
    }

    void handle(SipMessage response) {
        boolean isAwaited = pending != null && response.header("CSeq").equals(pending.header("CSeq"));
        if (!isAwaited || response.status() < 200) {
            return;
        }
        cancel();
        int status = response.status();
        if (status == 401 || status == 407) {
            answerChallenge(response);
        } else if (status < 300) {
            accepted(response);
        } else {
            fail("The server refused the registration (" + status + ")", RETRY_REFUSED_SECONDS);
        }
    }

    private void repeat(long waitMs, long waitedMs) {
        if (waitedMs >= SipTiming.GIVE_UP_MS) {
            fail("No answer from " + account.server, RETRY_SILENT_SECONDS);
            return;
        }
        socket.send(pending);
        timer = thread.schedule(() -> repeat(SipTiming.next(waitMs), waitedMs + waitMs), waitMs, TimeUnit.MILLISECONDS);
    }

    private void answerChallenge(SipMessage response) {
        if (hasSentCredentials) {
            fail("The server refused the extension or password", RETRY_REFUSED_SECONDS);
            return;
        }
        boolean isProxy = response.status() == 407;
        String challenge = response.header(isProxy ? "Proxy-Authenticate" : "WWW-Authenticate");
        try {
            String credentials = SipDigest.authorization(challenge, "REGISTER", registrarUri(), account.username,
                    account.password, socket.token());
            hasSentCredentials = true;
            pending = register(REGISTRATION_SECONDS).add(isProxy ? "Proxy-Authorization" : "Authorization", credentials);
            repeat(SipTiming.FIRST_RESEND_MS, 0);
        } catch (IllegalArgumentException error) {
            fail(error.getMessage(), RETRY_REFUSED_SECONDS);
        }
    }

    private void accepted(SipMessage response) {
        pending = null;
        long refreshMs = TimeUnit.SECONDS.toMillis(grantedSeconds(response)) * 4 / 5;
        timer = thread.schedule(this::start, refreshMs, TimeUnit.MILLISECONDS);
        listener.onRegistered();
    }

    private void fail(String problem, long retrySeconds) {
        cancel();
        pending = null;
        timer = thread.schedule(this::start, retrySeconds, TimeUnit.SECONDS);
        listener.onRegistrationFailed(problem);
    }

    /** The server may shorten the registration, in the Expires header. */
    private static int grantedSeconds(SipMessage response) {
        String expires = response.header("Expires");
        try {
            return expires == null ? REGISTRATION_SECONDS : Math.max(SHORTEST_SECONDS, Integer.parseInt(expires.trim()));
        } catch (NumberFormatException unreadable) {
            return REGISTRATION_SECONDS;
        }
    }

    private SipMessage register(int expiresSeconds) {
        String identity = "<sip:" + account.username + '@' + account.server + '>';
        return socket.request("REGISTER", registrarUri())
                .add("From", identity + ";tag=" + tag)
                .add("To", identity)
                .add("Call-ID", callId)
                .add("CSeq", ++sequence + " REGISTER")
                .add("Contact", socket.contact())
                .add("Expires", String.valueOf(expiresSeconds));
    }

    private String registrarUri() {
        return "sip:" + account.server;
    }

    private void cancel() {
        if (timer != null) {
            timer.cancel(false);
        }
    }
}
