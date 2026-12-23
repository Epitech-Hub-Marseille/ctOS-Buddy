package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.content.Context;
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
    private final Telephone telephone = new Telephone(this, SystemClock::elapsedRealtime,
            CallVoice.get().ours, CallVoice.get().theirs);
    private final CallVolume volume;
    private CallMicrophone line;
    private PhoneStatus last = PhoneStatus.off();

    /** @param videoMicrophone the microphone of the video stream, null before the link exists */
    PhoneFeature(Context context, Speaker speaker, Supplier<MicrophoneStreamer> videoMicrophone) {
        this.volume = new CallVolume(context);
        this.speaker = speaker;
        this.videoMicrophone = videoMicrophone;
    }

    void configure(PhoneAccount account) {
        telephone.configure(account);
    }

    void hangUp() {
        telephone.hangUp();
    }

    /** Calls a number of the PBX. Refused while the robot cannot take a call either. */
    /** A key pressed on the call page while on the line. */
    void sendDigit(char digit) {
        telephone.sendDigit(digit);
    }

    void dial(String number) {
        telephone.dial(number);
    }

    /** While true the speaker belongs to the call. */
    boolean isBusy() {
        PhoneStatus current = telephone.status();
        return current.isRinging() || current.isDialing() || current.isInCall();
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
        AppPreferences.CallGain gain = AppPreferences.get().callGain();
        telephone.setMaxGains(gain.heard, gain.sent);
        volume.raise();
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
        volume.restore();
    }

    @Override
    public void playTone(byte[] pcm) {
        speaker.play(pcm);
    }

    @Override
    public void playVoice(byte[] pcm) {
        speaker.say(AppPreferences.get().applyCallVolume(pcm));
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
            status.addEvent(Words.of(R.string.event_call_from, current.detail));
        } else if (current.isDialing()) {
            status.addEvent(Words.of(R.string.event_calling, current.detail));
        } else if (current.isInCall() && last.isDialing()) {
            status.addEvent(Words.of(R.string.event_call_answered_to, current.detail));
        } else if (current.isInCall()) {
            status.addEvent(Words.of(R.string.event_call_answered));
        } else if (last.isInCall()) {
            status.addEvent(Words.of(R.string.event_call_ended));
        } else if (current.state == SipPhone.State.FAILED) {
            status.addEvent(Words.of(R.string.event_phone, current.detail));
        }
    }

    private void holdVideoMicrophone(boolean isHeld) {
        MicrophoneStreamer microphone = videoMicrophone.get();
        if (microphone != null) {
            microphone.hold(Holds.Reason.PHONE_CALL, isHeld);
        }
    }
}
