package com.ctos.buddy.link.phone;

/** The keys of a telephone for menus of answering machines, as sound and as telephone-event numbers (RFC 4733). */
final class Dtmf {
    /** The position of a key is its telephone-event number. */
    static final String KEYS = "0123456789*#";
    static final int SAMPLE_RATE = 8_000;
    static final int TONE_MS = 120;
    static final int PAUSE_MS = 80;
    private static final int[] LOW_HZ = {941, 697, 697, 697, 770, 770, 770, 852, 852, 852, 941, 941};
    private static final int[] HIGH_HZ = {1336, 1209, 1336, 1477, 1209, 1336, 1477, 1209, 1336, 1477, 1209, 1477};
    private static final int AMPLITUDE = 5_500;

    private Dtmf() {
    }

    static int indexOf(char key) {
        return KEYS.indexOf(key);
    }

    /** The key as two tones then a pause, 16 bit little endian PCM at 8 kHz. For lines that take no telephone-event. */
    static byte[] tone(char key) {
        int index = indexOf(key);
        int toneSamples = SAMPLE_RATE * TONE_MS / 1_000;
        byte[] pcm = new byte[(toneSamples + SAMPLE_RATE * PAUSE_MS / 1_000) * 2];
        int fade = SAMPLE_RATE / 500;
        for (int at = 0; at < toneSamples; at++) {
            double envelope = Math.min(1, Math.min(at, toneSamples - 1 - at) / (double) fade);
            double angle = 2 * Math.PI * at / SAMPLE_RATE;
            int value = (int) (AMPLITUDE * envelope
                    * (Math.sin(angle * LOW_HZ[index]) + Math.sin(angle * HIGH_HZ[index])));
            pcm[at * 2] = (byte) value;
            pcm[at * 2 + 1] = (byte) (value >> 8);
        }
        return pcm;
    }
}
