package com.ctos.buddy.app;

import android.os.SystemClock;
import com.ctos.buddy.link.Holds;
import com.ctos.buddy.link.phone.PhoneAccount;
import com.ctos.buddy.link.phone.PhoneStatus;
import com.ctos.buddy.link.phone.SipPhone;
import com.ctos.buddy.link.phone.Telephone;
import java.util.function.Supplier;

/**
 * Connects the telephone to the speaker, the microphone and the screen. Calls are only taken while
 * the app is on screen, so the call banner and the microphone indicator are always visible.
 */
final class PhoneFeature implements Telephone.Handset {
    private final Speaker speaker;
    private final Supplier<MicrophoneStreamer> videoMicrophone;
    private final LinkStatusStore status = LinkStatusStore.get();
    private final Telephone telephone = new Telephone(this, SystemClock::elapsedRealtime);
    private CallMicrophone line;
    private PhoneStatus last = PhoneStatus.off();

    /** @param videoMicrophone the microphone of the video stream, null before the link exists */
    PhoneFeature(Speaker speaker, Supplier<MicrophoneStreamer> videoMicrophone) {
        this.speaker = speaker;
        this.videoMicrophone = videoMicrophone;
    }

    void configure(PhoneAccount account) {
        telephone.configure(account);
    }

    void hangUp() {
        telephone.hangUp();
    }

    /** While true the speaker belongs to the call. */
    boolean isBusy() {
        PhoneStatus current = telephone.status();
        return current.isRinging() || current.isInCall();
    }

    PhoneStatus status() {
        return telephone.status();
    }

    /** Ends a call the robot may no longer take part in. */
    void check() {
        if (isBusy() && !canAnswer()) {
            telephone.hangUp();
        }
    }

    @Override
    public boolean canAnswer() {
        return RobotHost.current() != null && !status.current().isParking;
    }

    @Override
    public void openLine() {
        holdVideoMicrophone(true);
        line = new CallMicrophone(telephone::sendSound, this::canAnswer, telephone::hangUp);
        line.start();
    }

    @Override
    public void closeLine() {
        if (line != null) {
            line.stop();
            line = null;
        }
        holdVideoMicrophone(false);
    }

    @Override
    public void playTone(byte[] pcm) {
        speaker.play(pcm);
    }

    @Override
    public void playVoice(byte[] pcm) {
        speaker.say(pcm);
    }

    @Override
    public void silence() {
        speaker.stop();
    }

    @Override
    public void onStatus(PhoneStatus current) {
        status.setPhone(current);
        if (current.state != last.state) {
            logChange(current);
        }
        last = current;
    }

    private void logChange(PhoneStatus current) {
        if (current.isRinging()) {
            status.addEvent("Phone call from " + current.detail);
        } else if (current.isInCall()) {
            status.addEvent("Call answered, the caller hears the room");
        } else if (last.isInCall()) {
            status.addEvent("Call ended");
        } else if (current.state == SipPhone.State.FAILED) {
            status.addEvent("Phone: " + current.detail);
        }
    }

    private void holdVideoMicrophone(boolean isHeld) {
        MicrophoneStreamer microphone = videoMicrophone.get();
        if (microphone != null) {
            microphone.hold(Holds.Reason.PHONE_CALL, isHeld);
        }
    }
}
