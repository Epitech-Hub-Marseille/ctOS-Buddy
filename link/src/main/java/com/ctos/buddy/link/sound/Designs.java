package com.ctos.buddy.link.sound;

/**
 * The designed sounds of the robot (decision 0023), one method each. They follow how interfaces of modern
 * thrillers and near-future films are scored: dry, short, mostly noise, thuds and glassy hits, with no
 * melody and no rising chimes. Each is a few hundred milliseconds at most.
 */
public final class Designs {
    private static final int PEAK = 9_000;

    private Designs() {
    }

    /** A new page opens: a soft air movement with a small tick on it. */
    static byte[] pageOpen(int rate) {
        return new Synth(rate, 190, 11)
                .noise(500, 2_600, 1.6, 0, 170, 0.8, 70)
                .tick(0, 0.5, 6)
                .fm(1_900, 2.7, 1.2, 105, 70, 0.25, 22)
                .pcm(PEAK * 8 / 10);
    }

    /** The main menu: a lower, wider version of the page sound. */
    static byte[] menuOpen(int rate) {
        return new Synth(rate, 230, 12)
                .noise(2_200, 380, 1.3, 0, 210, 0.9, 85)
                .thud(160, 70, 0, 120, 0.6)
                .tick(0, 0.4, 5)
                .pcm(PEAK * 8 / 10);
    }

    /** A data sweep: a narrow band of noise that runs up and rings a little. Scanning, searching. */
    static byte[] scan(int rate) {
        return new Synth(rate, 340, 13)
                .noise(380, 4_200, 5, 0, 280, 1, 130)
                .fm(3_100, 3.1, 0.8, 250, 90, 0.12, 25)
                .echo(60, 0.45, 3)
                .pcm(PEAK * 7 / 10);
    }

    /** Machine chatter: a burst of very short, bit-reduced blips on unrelated pitches. A transfer. */
    static byte[] dataBurst(int rate) {
        Synth burst = new Synth(rate, 240, 14);
        java.util.Random pitch = new java.util.Random(21);
        for (int blip = 0; blip < 11; blip++) {
            int start = blip * 19 + pitch.nextInt(7);
            burst.fm(900 + pitch.nextInt(2_600), 1.4 + pitch.nextInt(3), 1.5, start, 14, 0.5, 6);
        }
        return burst.crush(3, 14).pcm(PEAK * 6 / 10);
    }

    /** Access granted: a heavy bolt draws back, then a short glassy confirmation. */
    static byte[] unlock(int rate) {
        return new Synth(rate, 420, 15)
                .tick(0, 0.9, 7)
                .thud(210, 62, 0, 150, 1)
                .tick(120, 0.6, 5)
                .fm(1_180, 2.41, 2.4, 190, 220, 0.45, 70)
                .echo(85, 0.4, 2)
                .pcm(PEAK);
    }

    /** Locked again: the bolt goes home. Lower, shorter, no glass. */
    static byte[] lock(int rate) {
        return new Synth(rate, 260, 16)
                .tick(0, 0.7, 5)
                .thud(150, 48, 20, 170, 1)
                .tick(30, 0.35, 4)
                .pcm(PEAK);
    }

    /**
     * Refused: two hard, rough pulses of a growling buzz in the range the small speaker reproduces (a pure low buzz
     * did not carry), with grit noise and a crushed edge, at the full level of the effects.
     */
    static byte[] refused(int rate) {
        return new Synth(rate, 420, 17)
                .rough(210, 0, 150, 1, 70, 0.8)
                .rough(168, 190, 200, 1, 70, 0.8)
                .noise(1_400, 700, 0.7, 0, 150, 0.45, 110)
                .noise(1_400, 600, 0.7, 190, 200, 0.45, 140)
                .tick(0, 0.8, 5)
                .tick(190, 0.8, 5)
                .crush(3, 10)
                .pcm(PEAK);
    }

    /** A heavy low hit with a tail: for the moment something important changes. */
    static byte[] subDrop(int rate) {
        return new Synth(rate, 500, 18)
                .thud(110, 28, 0, 460, 1)
                .noise(900, 120, 0.9, 0, 220, 0.5, 90)
                .pcm(PEAK);
    }

    /** Something starts up: air drawn in that gets brighter, then a short tick, like a display switching on. */
    static byte[] powerUp(int rate) {
        return new Synth(rate, 480, 19)
                .noise(180, 3_800, 2.2, 0, 400, 0.8, 600)
                .fm(2_400, 1.5, 1.0, 410, 60, 0.3, 25)
                .tick(405, 0.6, 4)
                .pcm(PEAK * 7 / 10);
    }

    /** An alarm marker: a low two-note pulse, hard edged. */
    static byte[] warning(int rate) {
        return new Synth(rate, 480, 20)
                .buzz(146, 0, 190, 1)
                .buzz(110, 240, 220, 1)
                .thud(90, 45, 0, 100, 0.5)
                .echo(110, 0.35, 2)
                .pcm(PEAK);
    }

    /** The alarms of the emergencies, longer loops that follow. */
    /** AI network isolation, quiet, for the given number of seconds. */
    public static byte[] shutdownAlarm(int rate, int seconds) {
        return Alarms.shutdown(rate, seconds);
    }

    /** The bed of the lockdown, repeated for the given number of seconds. */
    public static byte[] lockdownBed(int rate, int seconds) {
        return Alarms.lockdown(rate, seconds);
    }

    /** Somebody is about to enter an emergency code. */
    public static byte[] emergencyNotice(int rate) {
        return Alarms.notice(rate);
    }
}
