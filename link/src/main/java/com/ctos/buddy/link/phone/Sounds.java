package com.ctos.buddy.link.phone;

/** Sounds of the telephone, all 16 bit little endian PCM, mono. */
final class Sounds {
    static final int SPEAKER_RATE = 16_000;
    private static final int AMPLITUDE = 9_000;
    private static final int WARNING_HZ = 880;
    private static final int RING_HZ = 440;
    private static final int BEEP_MS = 250;
    private static final int PAUSE_MS = 150;
    private static final int RING_MS = 1_000;
    private static final int RING_PAUSE_MS = 1_000;

    private Sounds() {
    }

    /** Two high beeps: from now on the caller hears the room. */
    static byte[] warningTone() {
        byte[] tone = new byte[bytes(2 * (BEEP_MS + PAUSE_MS))];
        write(tone, 0, BEEP_MS, WARNING_HZ);
        write(tone, bytes(BEEP_MS + PAUSE_MS), BEEP_MS, WARNING_HZ);
        return tone;
    }

    /** Ringing for as long as the call rings before it is answered. */
    static byte[] ringTone(int seconds) {
        byte[] tone = new byte[bytes(seconds * 1_000)];
        for (int at = 0; at + bytes(RING_MS) <= tone.length; at += bytes(RING_MS + RING_PAUSE_MS)) {
            write(tone, at, RING_MS, RING_HZ);
        }
        return tone;
    }

    static long durationMs(byte[] pcm) {
        return pcm.length * 1_000L / (SPEAKER_RATE * 2);
    }

    /** Doubles the 8 kHz of a telephone to the 16 kHz of the speaker, filling in between samples. */
    static byte[] toSpeakerRate(byte[] telephonePcm) {
        int samples = telephonePcm.length / 2;
        byte[] wide = new byte[samples * 4];
        for (int index = 0; index < samples; index++) {
            int current = sample(telephonePcm, index);
            int next = index + 1 < samples ? sample(telephonePcm, index + 1) : current;
            put(wide, index * 2, current);
            put(wide, index * 2 + 1, (current + next) / 2);
        }
        return wide;
    }

    private static int bytes(int milliseconds) {
        return SPEAKER_RATE * milliseconds / 1_000 * 2;
    }

    private static void write(byte[] pcm, int from, int milliseconds, int hertz) {
        for (int index = 0; index < bytes(milliseconds) / 2; index++) {
            double angle = 2 * Math.PI * hertz * index / SPEAKER_RATE;
            put(pcm, from / 2 + index, (int) (AMPLITUDE * Math.sin(angle)));
        }
    }

    private static int sample(byte[] pcm, int index) {
        return (short) ((pcm[index * 2] & 0xFF) | (pcm[index * 2 + 1] << 8));
    }

    private static void put(byte[] pcm, int index, int value) {
        pcm[index * 2] = (byte) value;
        pcm[index * 2 + 1] = (byte) (value >> 8);
    }
}
