package com.ctos.buddy.link.sound;

/**
 * The short sounds of the robot, made here from plain tones so that no sound files are needed.
 * 16 bit little endian PCM, mono.
 */
public enum Effect {
    /** A button was pressed. */
    CLICK(1800, 25),
    /** Something was accepted or went well. */
    CONFIRM(880, 60, 1320, 90),
    /** Something was declined or failed. */
    DENY(440, 80, 300, 130),
    /** A mode starts. */
    ENGAGE(660, 50, 990, 50, 1480, 90),
    /** A mode ends. */
    DISENGAGE(1480, 50, 990, 50, 660, 90),
    /** The robot wants the attention of somebody near it. */
    ALERT(1175, 90, 0, 40, 1175, 90, 1760, 160),
    /** A key of the dial pad. Lower and softer than CLICK, so that a number sounds like typing. */
    KEY(1250, 28),
    /** A call is being placed: three rising notes. */
    DIAL(784, 60, 988, 60, 1175, 100),
    /** The other side answered. */
    CALL_CONNECTED(988, 70, 1319, 70, 1760, 140),
    /** The call is over, falling notes. */
    CALL_ENDED(1175, 70, 880, 70, 587, 150),
    /** The wake-up button: a rising call for an AI, four notes. */
    AI_CALL(523, 70, 0, 30, 784, 70, 0, 30, 1047, 80, 0, 30, 1568, 150),
    /** The map opens. */
    MAP_OPEN(1047, 35, 1568, 55),

    // The designed sounds (decision 0023): noise, thuds and glassy hits instead of plain tones.
    /** A page of the robot opens. */
    PAGE_OPEN(Designs::pageOpen),
    /** The main menu opens. */
    MENU_OPEN(Designs::menuOpen),
    /** Something is being searched or read out. */
    SCAN(Designs::scan),
    /** Data goes over the line. */
    DATA_BURST(Designs::dataBurst),
    /** Access granted. */
    UNLOCK(Designs::unlock),
    /** Locked again. */
    LOCK(Designs::lock),
    /** Access refused. */
    REFUSED(Designs::refused),
    /** A heavy low hit for the moment something important changes. */
    SUB_DROP(Designs::subDrop),
    /** Something starts up. */
    POWER_UP(Designs::powerUp),
    /** A hard two-step warning. */
    WARNING(Designs::warning);

    private static final int AMPLITUDE = 6_000;
    /** Weight of the third harmonic, which gives the tones their electronic edge. */
    private static final double EDGE = 0.2;
    /** Fading each tone in and out keeps it from clicking. */
    private static final int FADE_MS = 4;

    /** Pairs of frequency in hertz and length in milliseconds, 0 hertz is a rest. */
    private final int[] tones;
    /** The designed sound of this effect, null for a plain tone. */
    private final Design design;

    /** How a designed sound is made, at the sample rate of the speaker. */
    interface Design {
        byte[] make(int samplesPerSecond);
    }

    Effect(int... tones) {
        this.tones = tones;
        this.design = null;
    }

    Effect(Design design) {
        this.tones = new int[0];
        this.design = design;
    }

    public byte[] pcm(int samplesPerSecond) {
        if (design != null) {
            return design.make(samplesPerSecond);
        }
        int total = 0;
        for (int tone = 1; tone < tones.length; tone += 2) {
            total += samplesPerSecond * tones[tone] / 1_000;
        }
        byte[] pcm = new byte[total * 2];
        int at = 0;
        for (int tone = 0; tone < tones.length; tone += 2) {
            at = write(pcm, at, tones[tone], samplesPerSecond * tones[tone + 1] / 1_000, samplesPerSecond);
        }
        return pcm;
    }

    private static int write(byte[] pcm, int at, int hertz, int samples, int rate) {
        int fade = rate * FADE_MS / 1_000;
        for (int index = 0; index < samples; index++) {
            double angle = 2 * Math.PI * hertz * index / rate;
            double loudness = Math.min(1, Math.min(index, samples - 1 - index) / (double) fade);
            int value = (int) (AMPLITUDE * loudness * (Math.sin(angle) + EDGE * Math.sin(3 * angle)));
            pcm[at * 2] = (byte) value;
            pcm[at * 2 + 1] = (byte) (value >> 8);
            at++;
        }
        return at;
    }
}
