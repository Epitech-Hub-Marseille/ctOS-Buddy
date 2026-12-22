package com.ctos.buddy.link.sound;

/**
 * Brings quiet speech up to a steady loudness: telephone sound arrives faint and the microphone of the
 * robot is far from the voice. The gain falls at once when the sound gets louder and rises slowly when
 * it gets quieter, never beyond a maximum, never so far that a peak clips, and never for what is only
 * noise. 16 bit little endian mono PCM. The loudness cap (decision 0015) still applies on the speaker.
 */
public final class VoiceGain {
    private static final double FULL_SCALE = 32_768;
    /** Below this loudness (about -50 dBFS) a piece is silence or hiss and is left as it is. */
    private static final double GATE = 0.003;
    /** How far the gain moves towards a higher value with each 20 ms piece. */
    private static final double RISE = 0.15;
    private static final double MAX_PEAK = 30_000;

    private final double targetLoudness;
    private double maxGain;
    private double gain = 1;

    /**
     * @param targetLoudness the loudness to aim for, as a fraction of full scale (0.12 is about -18 dBFS)
     * @param maxGain the most a quiet voice is raised, as a factor
     */
    public VoiceGain(double targetLoudness, double maxGain) {
        this.targetLoudness = targetLoudness;
        this.maxGain = maxGain;
    }

    public synchronized byte[] apply(byte[] pcm) {
        int samples = pcm.length / 2;
        if (samples == 0) {
            return pcm;
        }
        double energy = 0;
        int peak = 0;
        for (int index = 0; index < samples; index++) {
            int sample = read(pcm, index);
            energy += (double) sample * sample;
            peak = Math.max(peak, Math.abs(sample));
        }
        double loudness = Math.sqrt(energy / samples) / FULL_SCALE;
        if (loudness >= GATE) {
            double wanted = Math.max(1, Math.min(maxGain, targetLoudness / loudness));
            gain = wanted < gain ? wanted : gain + (wanted - gain) * RISE;
        }
        double used = peak == 0 ? gain : Math.min(gain, MAX_PEAK / peak);
        if (used <= 1) {
            return pcm;
        }
        byte[] louder = new byte[pcm.length];
        for (int index = 0; index < samples; index++) {
            int sample = (int) Math.round(read(pcm, index) * used);
            louder[2 * index] = (byte) sample;
            louder[2 * index + 1] = (byte) (sample >> 8);
        }
        return louder;
    }

    /** Changes the most a voice is raised, from the preferences. Takes effect with the next piece. */
    public synchronized void setMaxGain(double newMaxGain) {
        maxGain = Math.max(1, newMaxGain);
        gain = Math.min(gain, maxGain);
    }

    /** Back to no gain, for the start of a new call. */
    public synchronized void reset() {
        gain = 1;
    }

    private static short read(byte[] pcm, int index) {
        return (short) ((pcm[2 * index] & 0xFF) | (pcm[2 * index + 1] << 8));
    }
}
