package com.ctos.buddy.link.phone;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * A telephone: it registers an extension on a SIP server over UDP, rings, answers by itself, places
 * calls to numbers of the PBX and carries G.711 sound. Only the configured server can reach it,
 * because the socket is connected to that address.
 *
 * Everything that changes state runs on one thread, public methods hand over to it.
 */
public final class SipPhone {
    public enum State { REGISTERING, REGISTERED, DIALING, RINGING, IN_CALL, FAILED, OFF }

    public interface Listener {
        /** @param detail the caller while ringing or in a call, the number while dialing, the problem when failed, otherwise empty */
        void onState(State state, String detail);

        /** False while the robot must not be listened to, calls are then turned away. */
        boolean canAnswer();

        /** The call was answered. Sound may be sent from now on. */
        void onCallStarted(String caller);

        void onCallEnded();

        /** Sound of the caller, 16 bit PCM at 8 kHz. */
        void onSound(byte[] pcm);
    }

    private static final long RETRY_UNREACHABLE_SECONDS = 30;
    /** A call whose sound stopped for this long has been lost. */
    private static final long SOUND_CHECK_SECONDS = 30;
    /** A call that rings for this long without an answer is given up. */
    private static final long RING_GIVE_UP_SECONDS = 45;
    private static final long FAILURE_SHOWN_SECONDS = 5;
    /** What a keypad can write. Anything else could not be a number of the PBX. */
    private static final Pattern NUMBER = Pattern.compile("[0-9+*#]{1,32}");

    private final PhoneAccount account;
    private final Listener listener;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor();
    /** Keys take 200 ms each to send, so they wait in line here and not on the thread of the SIP messages. */
    private final java.util.concurrent.ExecutorService digits = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "dtmf");
        worker.setDaemon(true);
        return worker;
    });

    private SipSocket socket;
    private SipRegistration registration;
    private ScheduledFuture<?> callTimer;
    private ScheduledFuture<?> soundCheck;
    private IncomingCall call;
    private OutgoingCall outgoing;
    private int byeSequence;
    private boolean isRegistered;
    private volatile RtpStream activeSound;

    public SipPhone(PhoneAccount account, Listener listener) {
        this.account = account;
        this.listener = listener;
    }

    public void start() {
        run(this::open);
    }

    /** Ends a call, removes the registration and releases the sockets. The phone cannot be restarted. */
    public void stop() {
        run(() -> {
            digits.shutdownNow();
            endCall(true);
            hangUpOutgoing(null);
            release(outgoing);
            if (socket != null) {
                registration.remove();
                socket.close();
            }
            listener.onState(State.OFF, "");
            thread.shutdownNow();
        });
    }

    /** Refuses a ringing call, cancels a call being placed or ends the running one. */
    public void hangUp() {
        run(() -> {
            if (outgoing != null && !outgoing.isCancelled) {
                hangUpOutgoing(null);
            } else {
                endCall(true);
            }
        });
    }

    /**
     * Calls a number of the PBX. The state follows: DIALING, then IN_CALL, or FAILED with the reason
     * and back to REGISTERED a few seconds later.
     */
    public void dial(String number) {
        run(() -> startDial(number));
    }

    /** Sound of the robot for the caller, 16 bit PCM at 8 kHz. Ignored outside a call. */
    public void sendSound(byte[] pcm) {
        RtpStream sound = activeSound;
        if (sound == null) {
            return;
        }
        try {
            sound.send(pcm);
        } catch (IOException error) {
            run(() -> endCall(true));
        }
    }

    /**
     * A key pressed during a call, for the menus of answering machines. Sent as telephone-event when the
     * other side takes them, else as tones in the sound. Ignored outside a call and for any other key.
     */
    public void sendDigit(char digit) {
        RtpStream sound = activeSound;
        if (sound == null || Dtmf.indexOf(digit) < 0) {
            return;
        }
        digits.execute(() -> {
            try {
                sound.sendDigit(digit);
            } catch (IOException | InterruptedException error) {
                // the call watchdog ends a call whose network is gone
            }
        });
    }

    private void run(Runnable task) {
        try {
            thread.execute(task);
        } catch (RejectedExecutionException stopped) {
            // Late events after stop() have nothing left to change.
        }
    }

    private ScheduledFuture<?> later(Runnable task, long delayMs) {
        return thread.schedule(task, delayMs, TimeUnit.MILLISECONDS);
    }

    private void open() {
        try {
            socket = new SipSocket(account);
        } catch (IOException | RuntimeException error) {
            listener.onState(State.FAILED, "Cannot reach " + account.server + ": " + error.getMessage());
            later(this::open, TimeUnit.SECONDS.toMillis(RETRY_UNREACHABLE_SECONDS));
            return;
        }
        registration = new SipRegistration(account, socket, thread, new RegistrationEvents());
        socket.startReceiving(message -> run(() -> handle(message)));
        listener.onState(State.REGISTERING, "");
        registration.start();
    }

    private void handle(SipMessage message) {
        try {
            if (!message.isResponse()) {
                handleRequest(message);
            } else if ("REGISTER".equals(message.method())) {
                registration.handle(message);
            } else if ("INVITE".equals(message.method())) {
                handleInviteResponse(message); // answers to BYE and CANCEL need nothing
            }
        } catch (RuntimeException error) {
            // A message missing a required header. Dropping it is what a telephone does.
            listener.onState(State.FAILED, "Unreadable message from the server");
        }
    }

    private final class RegistrationEvents implements SipRegistration.Listener {
        @Override
        public void onRegistered() {
            boolean isNews = !isRegistered;
            isRegistered = true;
            if (isNews && call == null && outgoing == null) {
                listener.onState(State.REGISTERED, "");
            }
        }

        @Override
        public void onRegistrationFailed(String problem) {
            isRegistered = false;
            listener.onState(State.FAILED, problem);
        }
    }

    // Calls

    private void handleRequest(SipMessage request) {
        boolean isCurrentCall = call != null && call.callId.equals(request.header("Call-ID"));
        switch (request.method()) {
            case "INVITE":
                if (isCurrentCall) {
                    repeatOrRenegotiate(request);
                } else {
                    ring(request);
                }
                break;
            case "ACK":
                if (isCurrentCall && call.isAnswered) {
                    acknowledged();
                }
                break;
            case "CANCEL":
                socket.send(SipSocket.response(request, 200, "OK", isCurrentCall ? call.localTag : socket.token()));
                if (isCurrentCall && !call.isAnswered) {
                    socket.send(SipSocket.response(call.invite, 487, "Request Terminated", call.localTag));
                    forgetCall();
                }
                break;
            case "BYE":
                boolean isDialled = outgoing != null && outgoing.callId.equals(request.header("Call-ID"));
                boolean isKnown = isCurrentCall || isDialled;
                socket.send(SipSocket.response(request, isKnown ? 200 : 481, isKnown ? "OK" : "Call Does Not Exist", null));
                if (isCurrentCall) {
                    forgetCall();
                } else if (isDialled) {
                    forgetOutgoing();
                }
                break;
            case "OPTIONS":
            case "NOTIFY":
                socket.send(SipSocket.response(request, 200, "OK", socket.token()));
                break;
            default:
                socket.send(SipSocket.response(request, 501, "Not Implemented", socket.token()));
        }
    }

    private void ring(SipMessage invite) {
        String tag = socket.token();
        if (call != null || outgoing != null) {
            socket.send(SipSocket.response(invite, 486, "Busy Here", tag));
            return;
        }
        if (!listener.canAnswer()) {
            socket.send(SipSocket.response(invite, 480, "Temporarily Unavailable", tag));
            return;
        }
        Sdp offer;
        try {
            offer = Sdp.parseOffer(invite.body);
        } catch (IllegalArgumentException error) {
            socket.send(SipSocket.response(invite, 488, "Not Acceptable Here", tag));
            return;
        }
        call = new IncomingCall(invite, offer, tag);
        call.answer = SipSocket.response(invite, 180, "Ringing", tag).add("Contact", socket.contact());
        socket.send(call.answer);
        listener.onState(State.RINGING, call.caller());
        callTimer = later(this::answer, TimeUnit.SECONDS.toMillis(account.answerAfterSeconds));
    }

    private void answer() {
        if (!listener.canAnswer()) {
            endCall(true);
            return;
        }
        try {
            call.sound = new RtpStream();
        } catch (IOException error) {
            endCall(true);
            return;
        }
        call.sound.connectTo(call.offer);
        call.sound.startReceiving(listener::onSound);
        call.isAnswered = true;
        call.answer = accept(call.invite);
        resendAccept(SipTiming.FIRST_RESEND_MS, 0);
        activeSound = call.sound;
        listener.onCallStarted(call.caller());
        listener.onState(State.IN_CALL, call.caller());
        watchSound(0);
    }

    private SipMessage accept(SipMessage invite) {
        SipMessage ok = SipSocket.response(invite, 200, "OK", call.localTag)
                .add("Contact", socket.contact())
                .add("Content-Type", "application/sdp");
        ok.body = Sdp.answer(socket.localAddress, call.sound.localPort(), call.offer.payloadType, call.offer.eventPayloadType);
        return ok;
    }

    /** Over UDP the answer is repeated until the caller confirms it. */
    private void resendAccept(long waitMs, long waitedMs) {
        if (waitedMs >= SipTiming.GIVE_UP_MS) {
            endCall(true);
            return;
        }
        socket.send(call.answer);
        callTimer = later(() -> resendAccept(SipTiming.next(waitMs), waitedMs + waitMs), waitMs);
    }

    private void acknowledged() {
        call.isAcknowledged = true;
        cancel(callTimer);
    }

    /** The server repeats an INVITE it got no answer to, or sends a new one to move the sound. */
    private void repeatOrRenegotiate(SipMessage invite) {
        boolean isRepeat = invite.header("CSeq").equals(call.invite.header("CSeq"));
        if (isRepeat || !call.isAnswered) {
            socket.send(call.answer);
            return;
        }
        if (!invite.body.isEmpty()) {
            call.offer = Sdp.parseOffer(invite.body);
            call.sound.connectTo(call.offer);
        }
        socket.send(accept(invite));
    }

    private void watchSound(long packetsBefore) {
        soundCheck = thread.schedule(() -> {
            RtpStream sound = activeSound;
            if (sound == null) {
                return;
            }
            long packets = sound.packetsReceived();
            if (packets == packetsBefore) {
                hangUp();
            } else {
                watchSound(packets);
            }
        }, SOUND_CHECK_SECONDS, TimeUnit.SECONDS);
    }

    /** @param shouldTell false when the other side already knows the call is over */
    private void endCall(boolean shouldTell) {
        if (call == null) {
            return;
        }
        if (shouldTell) {
            socket.send(call.isAnswered ? bye() : SipSocket.response(call.invite, 603, "Decline", call.localTag));
        }
        forgetCall();
    }

    private void forgetCall() {
        cancel(callTimer);
        cancel(soundCheck);
        boolean wasAnswered = call.isAnswered;
        activeSound = null;
        if (call.sound != null) {
            call.sound.close();
        }
        call = null;
        if (wasAnswered) {
            listener.onCallEnded();
        }
        listener.onState(isRegistered ? State.REGISTERED : State.REGISTERING, "");
    }

    private SipMessage bye() {
        SipMessage bye = socket.request("BYE", call.remoteTarget());
        for (String route : call.invite.headers("Record-Route")) {
            bye.add("Route", route);
        }
        // Seen from this side the two ends of the INVITE swap places.
        String own = call.invite.header("To");
        return bye.add("From", own.contains(";tag=") ? own : own + ";tag=" + call.localTag)
                .add("To", call.invite.header("From"))
                .add("Call-ID", call.callId)
                .add("CSeq", ++byeSequence + " BYE");
    }

    // Calls placed by the robot

    private void startDial(String number) {
        if (socket == null || !isRegistered) {
            report("The telephone is not registered");
        } else if (call != null || (outgoing != null && !outgoing.isCancelled)) {
            report("Already on a call");
        } else if (!NUMBER.matcher(number).matches()) {
            report("Not a number the telephone can dial");
        } else if (!listener.canAnswer()) {
            report("The robot cannot call now");
        } else {
            place(number);
        }
    }

    private void place(String number) {
        release(outgoing); // a call cancelled a moment ago, still waiting for the server's last word
        RtpStream sound;
        try {
            sound = new RtpStream();
        } catch (IOException error) {
            report("No audio available");
            return;
        }
        OutgoingCall out = new OutgoingCall(number, account.server, socket.token() + socket.token(), socket.token(), sound);
        outgoing = out;
        out.invite = invite(out);
        listener.onState(State.DIALING, number);
        resendInvite(out, SipTiming.FIRST_RESEND_MS, 0);
    }

    private SipMessage invite(OutgoingCall out) {
        String identity = "<sip:" + account.username + '@' + account.server + '>';
        SipMessage invite = socket.request("INVITE", out.uri)
                .add("From", identity + ";tag=" + out.localTag)
                .add("To", "<" + out.uri + ">")
                .add("Call-ID", out.callId)
                .add("CSeq", out.sequence + " INVITE")
                .add("Contact", socket.contact())
                .add("Content-Type", "application/sdp");
        invite.body = Sdp.offer(socket.localAddress, out.sound.localPort());
        return invite;
    }

    /** Over UDP the INVITE is repeated until the server says anything. */
    private void resendInvite(OutgoingCall out, long waitMs, long waitedMs) {
        if (waitedMs >= SipTiming.GIVE_UP_MS) {
            failOutgoing(out, "No answer from " + account.server);
            return;
        }
        socket.send(out.invite);
        out.resend = later(() -> resendInvite(out, SipTiming.next(waitMs), waitedMs + waitMs), waitMs);
    }

    private void handleInviteResponse(SipMessage response) {
        OutgoingCall out = outgoing;
        String sequence = response.header("CSeq");
        if (out == null || sequence == null || !sequence.equals(out.sequence + " INVITE")
                || !out.callId.equals(response.header("Call-ID"))) {
            return;
        }
        int status = response.status();
        if (status < 200) {
            cancel(out.resend);
            if (out.ringTimer == null && !out.isCancelled) {
                out.ringTimer = later(() -> {
                    if (outgoing == out) {
                        hangUpOutgoing("No answer");
                    }
                }, TimeUnit.SECONDS.toMillis(RING_GIVE_UP_SECONDS));
            }
        } else if (status < 300) {
            answered(out, response);
        } else {
            refused(out, response);
        }
    }

    private void refused(OutgoingCall out, SipMessage response) {
        cancel(out.resend);
        // The ACK of a failure repeats the INVITE's branch: it belongs to that transaction.
        socket.send(new SipMessage("ACK " + out.uri + " SIP/2.0")
                .add("Via", out.invite.header("Via"))
                .add("Max-Forwards", "70")
                .add("From", out.invite.header("From"))
                .add("To", response.header("To"))
                .add("Call-ID", out.callId)
                .add("CSeq", out.sequence + " ACK"));
        int status = response.status();
        if (out.isCancelled) {
            release(out);
        } else if ((status == 401 || status == 407) && !out.hasSentCredentials) {
            answerChallenge(out, response);
        } else {
            failOutgoing(out, describe(status));
        }
    }

    private void answerChallenge(OutgoingCall out, SipMessage response) {
        boolean isProxy = response.status() == 407;
        String challenge = response.header(isProxy ? "Proxy-Authenticate" : "WWW-Authenticate");
        if (challenge == null) {
            failOutgoing(out, describe(response.status()));
            return;
        }
        try {
            String credentials = SipDigest.authorization(challenge, "INVITE", out.uri, account.username,
                    account.password, socket.token());
            out.hasSentCredentials = true;
            out.sequence++;
            out.invite = invite(out).add(isProxy ? "Proxy-Authorization" : "Authorization", credentials);
            resendInvite(out, SipTiming.FIRST_RESEND_MS, 0);
        } catch (IllegalArgumentException error) {
            failOutgoing(out, error.getMessage());
        }
    }

    private void answered(OutgoingCall out, SipMessage response) {
        if (out.isAnswered) {
            socket.send(ack(out)); // the server repeats its answer until it gets the ACK
            return;
        }
        cancel(out.resend);
        cancel(out.ringTimer);
        out.learnRoute(response);
        socket.send(ack(out));
        Sdp sound = null;
        try {
            sound = Sdp.parseOffer(response.body);
        } catch (IllegalArgumentException noAudio) {
            // answered below
        }
        if (out.isCancelled || sound == null) {
            socket.send(bye(out)); // answered after the person gave up, or with sound the robot cannot play
            if (out.isCancelled) {
                release(out);
            } else {
                failOutgoing(out, describe(488));
            }
            return;
        }
        out.isAnswered = true;
        out.sound.connectTo(sound);
        out.sound.startReceiving(listener::onSound);
        activeSound = out.sound;
        listener.onCallStarted(out.number);
        listener.onState(State.IN_CALL, out.number);
        watchSound(0);
    }

    private SipMessage ack(OutgoingCall out) {
        return inDialog("ACK", out, out.sequence);
    }

    private SipMessage bye(OutgoingCall out) {
        return inDialog("BYE", out, out.sequence + 1);
    }

    private SipMessage inDialog(String method, OutgoingCall out, int sequence) {
        SipMessage message = socket.request(method, out.remoteTarget);
        for (String route : out.routes) {
            message.add("Route", route);
        }
        return message.add("From", out.invite.header("From"))
                .add("To", out.remoteTo)
                .add("Call-ID", out.callId)
                .add("CSeq", sequence + " " + method);
    }

    /**
     * Ends the call being placed or the running one.
     *
     * @param reason what the screen shows, null when the person ended it themselves
     */
    private void hangUpOutgoing(String reason) {
        OutgoingCall out = outgoing;
        if (out == null || out.isCancelled) {
            return;
        }
        if (out.isAnswered) {
            socket.send(bye(out));
            forgetOutgoing();
            return;
        }
        out.isCancelled = true;
        cancel(out.resend);
        cancel(out.ringTimer);
        // A CANCEL repeats the INVITE's branch. The server answers the INVITE with 487 and wants an ACK.
        socket.send(new SipMessage("CANCEL " + out.uri + " SIP/2.0")
                .add("Via", out.invite.header("Via"))
                .add("Max-Forwards", "70")
                .add("From", out.invite.header("From"))
                .add("To", "<" + out.uri + ">")
                .add("Call-ID", out.callId)
                .add("CSeq", out.sequence + " CANCEL"));
        out.ringTimer = later(() -> release(out), TimeUnit.SECONDS.toMillis(FAILURE_SHOWN_SECONDS));
        if (reason == null) {
            listener.onState(isRegistered ? State.REGISTERED : State.REGISTERING, "");
        } else {
            report(reason);
        }
    }

    private void failOutgoing(OutgoingCall out, String problem) {
        release(out);
        report(problem);
    }

    /** The call ended, from either side. */
    private void forgetOutgoing() {
        OutgoingCall out = outgoing;
        boolean wasAnswered = out != null && out.isAnswered;
        release(out);
        if (wasAnswered) {
            listener.onCallEnded();
        }
        listener.onState(isRegistered ? State.REGISTERED : State.REGISTERING, "");
    }

    /** Frees the timers and the sound socket of a call. Says nothing to the listener. */
    private void release(OutgoingCall out) {
        if (out == null) {
            return;
        }
        cancel(out.resend);
        cancel(out.ringTimer);
        if (outgoing == out) {
            cancel(soundCheck);
            activeSound = null;
            outgoing = null;
        }
        out.sound.close();
    }

    /** Shows why a call did not happen, then goes back to the calm state. */
    private void report(String problem) {
        listener.onState(State.FAILED, problem);
        later(() -> {
            if (call == null && outgoing == null) {
                listener.onState(isRegistered ? State.REGISTERED : State.REGISTERING, "");
            }
        }, TimeUnit.SECONDS.toMillis(FAILURE_SHOWN_SECONDS));
    }

    private static String describe(int status) {
        switch (status) {
            case 404:
            case 604:
                return "Number not found";
            case 486:
            case 600:
                return "Busy";
            case 480:
                return "Not available";
            case 401:
            case 403:
            case 407:
                return "The PBX does not let this extension call that number";
            case 603:
                return "Declined";
            case 408:
            case 504:
                return "No answer";
            case 415:
            case 488:
                return "No sound both sides understand";
            default:
                return "Call failed (" + status + ")";
        }
    }

    private static void cancel(ScheduledFuture<?> timer) {
        if (timer != null) {
            timer.cancel(false);
        }
    }
}
