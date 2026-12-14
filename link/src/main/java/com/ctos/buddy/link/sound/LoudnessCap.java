package com.ctos.buddy.link.sound;

/**
 * Keeps what the app plays under a maximal loudness, because loud sound is suspected of locking up the
 * audio of the Buddy. Quiet sound is left untouched, loud sound is turned down (decision 0015).
 */
public final class LoudnessCap {
    /** 20 ms of 16 kHz sound. */
    static final int WINDOW_SAMPLES = 320;
    /** Average level one window may reach. ctOS announcements, which play safely, reach about -9 dB. */
    static final double MAX_AVERAGE_DB = -10;
    static final double MAX_PEAK_DB = -2;

    private static final double FULL_SCALE = 32_768;
    private static final double MAX_AVERAGE = FULL_SCALE * Math.pow(10, MAX_AVERAGE_DB / 20);
    private static final double MAX_PEAK = FULL_SCALE * Math.pow(10, MAX_PEAK_DB / 20);

    private LoudnessCap() {
    }

    /** Returns a capped copy of 16 bit little endian mono PCM. */
    public static byte[] apply(byte[] pcm) {
        byte[] capped = pcm.clone();
        int sampleCount = pcm.length / 2;
        for (int start = 0; start < sampleCount; start += WINDOW_SAMPLES) {
            capWindow(capped, start, Math.min(sampleCount, start + WINDOW_SAMPLES));
        }
        return capped;
    }

    private static void capWindow(byte[] pcm, int start, int end) {
        double energy = 0;
        int peak = 0;
        for (int index = start; index < end; index++) {
            int sample = read(pcm, index);
            energy += (double) sample * sample;
            peak = Math.max(peak, Math.abs(sample));
        }
        if (peak == 0) {
            return;
        }
        double average = Math.sqrt(energy / (end - start));
        double gain = Math.min(1, Math.min(MAX_AVERAGE / average, MAX_PEAK / peak));
        if (gain < 1) {
            for (int index = start; index < end; index++) {
                write(pcm, index, (int) (read(pcm, index) * gain));
            }
        }
    }

    private static short read(byte[] pcm, int index) {
        return (short) ((pcm[2 * index] & 0xFF) | (pcm[2 * index + 1] << 8));
    }

    private static void write(byte[] pcm, int index, int sample) {
        pcm[2 * index] = (byte) sample;
        pcm[2 * index + 1] = (byte) (sample >> 8);
    }
}
