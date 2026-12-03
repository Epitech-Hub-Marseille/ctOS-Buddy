package com.ctos.buddy.link.phone;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * A telephone that can only be called: it registers an extension on a SIP server over UDP, rings,
 * answers by itself and carries G.711 sound. It cannot place calls. Only the configured server can
 * reach it, because the socket is connected to that address.
 *
 * Everything that changes state runs on one thread, public methods hand over to it.
 */
public final class SipPhone {
    public enum State { REGISTERING, REGISTERED, RINGING, IN_CALL, FAILED, OFF }

    public interface Listener {
        /** @param detail the caller while ringing or in a call, the problem when failed, otherwise empty */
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

    private final PhoneAccount account;
    private final Listener listener;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor();

    private SipSocket socket;
    private SipRegistration registration;
    private ScheduledFuture<?> callTimer;
    private ScheduledFuture<?> soundCheck;
    private IncomingCall call;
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
            endCall(true);
            if (socket != null) {
                registration.remove();
                socket.close();
            }
            listener.onState(State.OFF, "");
            thread.shutdownNow();
        });
    }

    /** Refuses a ringing call or ends the running one. */
    public void hangUp() {
        run(() -> endCall(true));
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
                registration.handle(message); // answers to BYE need nothing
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
            if (isNews && call == null) {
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
                socket.send(SipSocket.response(request, isCurrentCall ? 200 : 481, isCurrentCall ? "OK" : "Call Does Not Exist", null));
                if (isCurrentCall) {
                    forgetCall();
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
        if (call != null) {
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
        ok.body = Sdp.answer(socket.localAddress, call.sound.localPort(), call.offer.payloadType);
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
            long packets = call.sound.packetsReceived();
            if (packets == packetsBefore) {
                endCall(true);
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

    private static void cancel(ScheduledFuture<?> timer) {
        if (timer != null) {
            timer.cancel(false);
        }
    }
}
