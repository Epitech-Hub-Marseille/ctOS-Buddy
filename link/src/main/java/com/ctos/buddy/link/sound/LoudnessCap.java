package com.ctos.buddy.link.sound;

/**
 * Keeps what the app plays under a maximal loudness, because the audio of the Buddy locked up on a loud
 * announcement. Quiet sound is left untouched, loud sound is turned down (decision 0015).
 */
public final class LoudnessCap {
    /** 20 ms of 16 kHz sound. */
    static final int WINDOW_SAMPLES = 320;
    /** One second of 16 kHz sound. */
    static final int LONG_WINDOW_SAMPLES = 16_000;
    /*
     * The announcement that locked the audio up peaked at 0 dBFS, averaged -9.8 and reached -4.2 over
     * 20 ms. Each limit is 15 % of amplitude (1.4 dB) under that.
     */
    static final double MAX_AVERAGE_DB = -11.2;
    static final double MAX_BURST_DB = -5.6;
    static final double MAX_PEAK_DB = -1.4;

    private static final double FULL_SCALE = 32_768;
    private static final double MAX_AVERAGE = FULL_SCALE * Math.pow(10, MAX_AVERAGE_DB / 20);
    private static final double MAX_BURST = FULL_SCALE * Math.pow(10, MAX_BURST_DB / 20);
    private static final double MAX_PEAK = FULL_SCALE * Math.pow(10, MAX_PEAK_DB / 20);

    private LoudnessCap() {
    }

    /** Returns a capped copy of 16 bit little endian mono PCM. */
    public static byte[] apply(byte[] pcm) {
        byte[] capped = pcm.clone();
        // Short bursts first, then what stays loud for longer.
        capEach(capped, WINDOW_SAMPLES, MAX_BURST);
        capEach(capped, LONG_WINDOW_SAMPLES, MAX_AVERAGE);
        return capped;
    }

    private static void capEach(byte[] pcm, int windowSamples, double maxAverage) {
        int sampleCount = pcm.length / 2;
        for (int start = 0; start < sampleCount; start += windowSamples) {
            capWindow(pcm, start, Math.min(sampleCount, start + windowSamples), maxAverage);
        }
    }

    private static void capWindow(byte[] pcm, int start, int end, double maxAverage) {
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
        double gain = Math.min(1, Math.min(maxAverage / average, MAX_PEAK / peak));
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
