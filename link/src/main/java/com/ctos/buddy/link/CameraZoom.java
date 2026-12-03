package com.ctos.buddy.link;

/**
 * Digital zoom: which centre part of the camera sensor goes into the video. The sensor is 4224 pixels
 * wide and the video 1280, so detail is real up to about 3.3x and slightly enlarged beyond that.
 */
public final class CameraZoom {
    public static final double MIN_LEVEL = 1;
    public static final double MAX_LEVEL = 4;

    private volatile double level = MIN_LEVEL;

    public double level() {
        return level;
    }

    public void set(double requested) {
        level = DriveSafety.clamp(requested, MIN_LEVEL, MAX_LEVEL);
    }

    public void reset() {
        level = MIN_LEVEL;
    }

    /** The centred area to keep of a picture, as {left, top, width, height}. */
    public int[] cropOf(int width, int height) {
        double current = level;
        int cropWidth = (int) Math.round(width / current);
        int cropHeight = (int) Math.round(height / current);
        return new int[] {(width - cropWidth) / 2, (height - cropHeight) / 2, cropWidth, cropHeight};
    }
}
