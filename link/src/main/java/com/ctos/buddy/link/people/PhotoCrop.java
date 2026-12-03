package com.ctos.buddy.link.people;

/** The part of a camera picture that becomes the photo of a person: the face with some room around it. */
public final class PhotoCrop {
    private static final double MARGIN = 0.3;
    /** Positions up to this are taken as fractions of the picture, larger ones as pixels. */
    private static final float LARGEST_FRACTION = 1.5f;
    public final int left;
    public final int top;
    public final int width;
    public final int height;

    private PhotoCrop(int left, int top, int width, int height) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
    }

    /**
     * @param face left, top, right and bottom of the face. The guide does not say whether the vision
     *     service answers in pixels or in fractions of the picture, so both are accepted.
     * @return the area to cut out, or null when the positions do not describe one
     */
    public static PhotoCrop around(float[] face, int pictureWidth, int pictureHeight) {
        double[] pixels = inPixels(face, pictureWidth, pictureHeight);
        double marginX = (pixels[2] - pixels[0]) * MARGIN;
        double marginY = (pixels[3] - pixels[1]) * MARGIN;
        int left = (int) Math.max(0, pixels[0] - marginX);
        int top = (int) Math.max(0, pixels[1] - marginY);
        int right = (int) Math.min(pictureWidth, pixels[2] + marginX);
        int bottom = (int) Math.min(pictureHeight, pixels[3] + marginY);
        return right > left && bottom > top ? new PhotoCrop(left, top, right - left, bottom - top) : null;
    }

    /** Left, top, right and bottom in pixels, from pixels or fractions as the vision service gives them. */
    public static double[] inPixels(float[] face, int pictureWidth, int pictureHeight) {
        boolean isFraction = face[2] <= LARGEST_FRACTION && face[3] <= LARGEST_FRACTION;
        double scaleX = isFraction ? pictureWidth : 1;
        double scaleY = isFraction ? pictureHeight : 1;
        return new double[] {face[0] * scaleX, face[1] * scaleY, face[2] * scaleX, face[3] * scaleY};
    }
}
