package com.ctos.buddy.link.people;

/**
 * How large the profiler card is drawn, as a share of the picture height used as its unit. The card is
 * about as tall as the face it belongs to, within limits: below the smallest its text cannot be read on
 * the robot screen, above the largest a close face would get a card that covers the picture.
 * The console and the visual shell of an AI use the same numbers.
 */
public final class ProfilerScale {
    static final float SMALLEST = 0.38f;
    static final float LARGEST = 0.6f;
    /** Height of a card with a handful of strips, in units. */
    static final float CARD_HEIGHT = 0.25f;

    private ProfilerScale() {
    }

    /** @param faceHeightShare height of the face box as a share of the picture height */
    public static float of(float faceHeightShare) {
        return Math.max(SMALLEST, Math.min(LARGEST, faceHeightShare / CARD_HEIGHT));
    }
}
