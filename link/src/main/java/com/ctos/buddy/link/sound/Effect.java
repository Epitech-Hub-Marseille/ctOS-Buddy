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
    ALERT(1175, 90, 0, 40, 1175, 90, 1760, 160);

    private static final int AMPLITUDE = 6_000;
    /** Weight of the third harmonic, which gives the tones their electronic edge. */
    private static final double EDGE = 0.2;
    /** Fading each tone in and out keeps it from clicking. */
    private static final int FADE_MS = 4;

    /** Pairs of frequency in hertz and length in milliseconds, 0 hertz is a rest. */
    private final int[] tones;

    Effect(int... tones) {
        this.tones = tones;
    }

    public byte[] pcm(int samplesPerSecond) {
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
