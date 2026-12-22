package com.ctos.buddy.link.sound;

/**
 * The loudness of one voice over the last few seconds, for the traces on the call page. Sound is added
 * as it comes, and a clock calls {@link #tick()} at a steady pace, so that silence draws as a flat line
 * even when no sound arrives at all.
 */
public final class LevelTrace {
    public static final int POINTS = 64;

    private final double[] points = new double[POINTS];
    private double bucket;

    /** Loudness of one piece of sound as a fraction of full scale, 0 to 1. */
    public static double loudness(byte[] pcm) {
        int samples = pcm.length / 2;
        if (samples == 0) {
            return 0;
        }
        double energy = 0;
        for (int index = 0; index < samples; index++) {
            double sample = (short) ((pcm[2 * index] & 0xFF) | (pcm[2 * index + 1] << 8));
            energy += sample * sample;
        }
        return Math.sqrt(energy / samples) / 32_768;
    }

    public synchronized void add(double level) {
        bucket = Math.max(bucket, level);
    }

    /** Closes the point being collected and starts the next. */
    public synchronized void tick() {
        System.arraycopy(points, 1, points, 0, POINTS - 1);
        points[POINTS - 1] = bucket;
        bucket = 0;
    }

    /** Oldest first, {@link #POINTS} of them. */
    public synchronized double[] snapshot() {
        return points.clone();
    }

    public synchronized void clear() {
        java.util.Arrays.fill(points, 0);
        bucket = 0;
    }
}
