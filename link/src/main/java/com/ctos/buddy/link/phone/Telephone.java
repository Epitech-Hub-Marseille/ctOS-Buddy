package com.ctos.buddy.link.phone;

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

    private final Handset handset;
    private final LongSupplier clock;
    private SipPhone phone;
    private PhoneAccount account;
    private PhoneStatus status = PhoneStatus.off();
    private boolean isLineOpen;
    private long toneEndsAt;

    public Telephone(Handset handset, LongSupplier clock) {
        this.handset = handset;
        this.clock = clock;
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

    /** Declines a ringing call or ends the running one. */
    public synchronized void hangUp() {
        if (phone != null) {
            phone.hangUp();
        }
    }

    /** Sound of the room for the caller, 16 bit PCM at 8 kHz. */
    public synchronized void sendSound(byte[] pcm) {
        if (phone != null && isLineOpen) {
            phone.sendSound(pcm);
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
        byte[] warning = Sounds.warningTone();
        handset.playTone(warning);
        toneEndsAt = clock.getAsLong() + Sounds.durationMs(warning);
        isLineOpen = true;
        handset.openLine();
    }

    synchronized void heard(byte[] telephonePcm) {
        // The caller's voice would cut the warning tone short, so it waits for the tone to end.
        if (isLineOpen && clock.getAsLong() >= toneEndsAt) {
            handset.playVoice(Sounds.toSpeakerRate(telephonePcm));
        }
    }

    synchronized void changed(SipPhone.State state, String detail) {
        if (status.isRinging() && state != SipPhone.State.IN_CALL && state != SipPhone.State.RINGING) {
            handset.silence(); // the caller gave up, the ring tone must not go on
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
