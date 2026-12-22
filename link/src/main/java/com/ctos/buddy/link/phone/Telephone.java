package com.ctos.buddy.link.phone;

import com.ctos.buddy.link.sound.Effect;
import com.ctos.buddy.link.sound.LevelTrace;
import com.ctos.buddy.link.sound.VoiceGain;
import java.util.function.LongSupplier;

/**
 * The robot's telephone: keeps the SipPhone of the account the server configured and connects it to
 * the speaker and microphone of the robot. A ring tone and a warning tone make sure that someone
 * near the robot hears that a call comes in and that the room can be heard.
 */
public final class Telephone {
    /** What the robot does for the telephone. */
    public interface Handset {
        boolean canAnswer();

        /** Starts the microphone, which hands its sound to sendSound. */
        void openLine();

        void closeLine();

        /** Plays a whole tone, 16 bit PCM at 16 kHz. */
        void playTone(byte[] pcm);

        /** Plays a piece of the caller's voice, 16 bit PCM at 16 kHz. */
        void playVoice(byte[] pcm);

        void silence();

        void onStatus(PhoneStatus status);
    }

    private static final int RINGBACK_SECONDS = 45;

    /** What the caller says and what the robot hears are both faint, so both are brought up (decision 0021). */
    private static final double VOICE_TARGET = 0.12;
    private static final double MAX_GAIN_HEARD = 6;
    private static final double MAX_GAIN_SENT = 10;

    private final Handset handset;
    private final LongSupplier clock;
    private final VoiceGain heardGain = new VoiceGain(VOICE_TARGET, MAX_GAIN_HEARD);
    private final VoiceGain sentGain = new VoiceGain(VOICE_TARGET, MAX_GAIN_SENT);
    private final LevelTrace ours;
    private final LevelTrace theirs;
    private SipPhone phone;
    private PhoneAccount account;
    private PhoneStatus status = PhoneStatus.off();
    private boolean isLineOpen;
    private long toneEndsAt;

    public Telephone(Handset handset, LongSupplier clock) {
        this(handset, clock, new LevelTrace(), new LevelTrace());
    }

    /** @param ours filled with the loudness of what the robot sends, theirs with what the other side says */
    public Telephone(Handset handset, LongSupplier clock, LevelTrace ours, LevelTrace theirs) {
        this.handset = handset;
        this.clock = clock;
        this.ours = ours;
        this.theirs = theirs;
    }

    /** Registers this account in place of the current one. Null switches the telephone off. */
    public synchronized void configure(PhoneAccount newAccount) {
        if (phone != null) {
            phone.stop();
            phone = null;
        }
        closeLine();
        account = newAccount;
        update(PhoneStatus.off());
        if (newAccount != null) {
            Events events = new Events();
            phone = new SipPhone(newAccount, events);
            events.owner = phone;
            phone.start();
        }
    }

    /** Places a call to a number of the PBX. The status shows how it goes. */
    public synchronized void dial(String number) {
        if (phone != null) {
            phone.dial(number);
        }
    }

    /** A key pressed during a call, to move through the menu of an answering machine. */
    public synchronized void sendDigit(char digit) {
        if (phone != null && status.isInCall()) {
            phone.sendDigit(digit);
        }
    }

    /** How far the caller and the microphone are raised, from the preferences of the app. */
    public synchronized void setMaxGains(double heard, double sent) {
        heardGain.setMaxGain(heard);
        sentGain.setMaxGain(sent);
    }

    /** Declines a ringing call, cancels a call being placed or ends the running one. */
    public synchronized void hangUp() {
        if (phone != null) {
            phone.hangUp();
        }
    }

    /** Sound of the room for the caller, 16 bit PCM at 8 kHz. */
    public synchronized void sendSound(byte[] pcm) {
        if (!isLineOpen) {
            return;
        }
        byte[] louder = sentGain.apply(pcm);
        ours.add(LevelTrace.loudness(louder));
        if (phone != null) {
            phone.sendSound(louder);
        }
    }

    public synchronized PhoneStatus status() {
        return status;
    }

    synchronized void ringing(String caller) {
        handset.playTone(Sounds.ringTone(account.answerAfterSeconds));
        update(new PhoneStatus(SipPhone.State.RINGING, caller));
    }

    synchronized void callStarted() {
        heardGain.reset();
        sentGain.reset();
        ours.clear();
        theirs.clear();
        if (status.isDialing()) {
            // Whoever placed the call knows the line is open, so no warning: the ringback ends with the
            // answer, and a short tone tells that it was taken. Effects are muted during a call, hence here.
            handset.silence();
            byte[] connected = Effect.CALL_CONNECTED.pcm(Sounds.SPEAKER_RATE);
            handset.playTone(connected);
            toneEndsAt = clock.getAsLong() + Sounds.durationMs(connected);
        } else {
            byte[] warning = Sounds.warningTone();
            handset.playTone(warning);
            toneEndsAt = clock.getAsLong() + Sounds.durationMs(warning);
        }
        isLineOpen = true;
        handset.openLine();
    }

    synchronized void heard(byte[] telephonePcm) {
        // The caller's voice would cut the warning tone short, so it waits for the tone to end.
        byte[] louder = heardGain.apply(telephonePcm);
        if (isLineOpen) {
            theirs.add(LevelTrace.loudness(louder));
        }
        if (isLineOpen && clock.getAsLong() >= toneEndsAt) {
            handset.playVoice(Sounds.toSpeakerRate(louder));
        }
    }

    synchronized void changed(SipPhone.State state, String detail) {
        if (status.isRinging() && state != SipPhone.State.IN_CALL && state != SipPhone.State.RINGING) {
            handset.silence(); // the caller gave up, the ring tone must not go on
        }
        if (status.isDialing() && state != SipPhone.State.DIALING && state != SipPhone.State.IN_CALL) {
            handset.silence(); // nobody answered
        }
        if (state == SipPhone.State.DIALING && !status.isDialing()) {
            handset.playTone(Sounds.ringTone(RINGBACK_SECONDS));
        }
        update(new PhoneStatus(state, detail));
    }

    synchronized void closeLine() {
        if (isLineOpen) {
            isLineOpen = false;
            handset.closeLine();
            handset.silence();
        } else if (status.isRinging()) {
            handset.silence();
        }
    }

    private void update(PhoneStatus newStatus) {
        status = newStatus;
        handset.onStatus(newStatus);
    }

    /** Passes on the events of one SipPhone, and drops those of a phone that was replaced. */
    private final class Events implements SipPhone.Listener {
        private SipPhone owner;

        private boolean isCurrent() {
            return phone == owner;
        }

        @Override
        public void onState(SipPhone.State state, String detail) {
            synchronized (Telephone.this) {
                if (!isCurrent()) {
                    return;
                }
                if (state == SipPhone.State.RINGING) {
                    ringing(detail);
                } else {
                    changed(state, detail);
                }
            }
        }

        @Override
        public boolean canAnswer() {
            return handset.canAnswer();
        }

        @Override
        public void onCallStarted(String caller) {
            synchronized (Telephone.this) {
                if (isCurrent()) {
                    callStarted();
                }
            }
        }

        @Override
        public void onCallEnded() {
            synchronized (Telephone.this) {
                if (isCurrent()) {
                    closeLine();
                }
            }
        }

        @Override
        public void onSound(byte[] pcm) {
            synchronized (Telephone.this) {
                if (isCurrent()) {
                    heard(pcm);
                }
            }
        }
    }
}
