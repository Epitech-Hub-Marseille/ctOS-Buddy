package com.ctos.buddy.link.people;

/** A rectangle in a picture, as fractions of its width and height. */
public final class FaceBox {
    public final float left;
    public final float top;
    public final float right;
    public final float bottom;

    public FaceBox(float left, float top, float right, float bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    /** The same box in a mirrored picture. */
    public FaceBox mirrored() {
        return new FaceBox(1 - right, top, 1 - left, bottom);
    }

    /** Shared area divided by covered area: 0 for boxes apart, 1 for the same box. */
    public double overlapWith(FaceBox other) {
        double width = Math.min(right, other.right) - Math.max(left, other.left);
        double height = Math.min(bottom, other.bottom) - Math.max(top, other.top);
        if (width <= 0 || height <= 0) {
            return 0;
        }
        double shared = width * height;
        return shared / (area() + other.area() - shared);
    }

    private double area() {
        return (double) (right - left) * (bottom - top);
    }

    /**
     * Where a label of this size goes: right of the box, else left of it, else under it, and always
     * inside the picture. All lengths are in the same unit as this box.
     *
     * @return left and top of the label
     */
    public float[] placeLabel(float labelWidth, float labelHeight, float gap, float pictureWidth, float pictureHeight) {
        float x = right + gap;
        float y = top;
        if (x + labelWidth > pictureWidth) {
            x = left - gap - labelWidth;
        }
        if (x < 0) {
            x = left;
            y = bottom + gap;
        }
        return new float[] {
                Math.max(0, Math.min(x, pictureWidth - labelWidth)),
                Math.max(0, Math.min(y, pictureHeight - labelHeight))};
    }
}
