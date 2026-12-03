package com.ctos.buddy.link.people;

/** Whether the camera sees what an enrolment needs, and if not, what the person can do about it. */
public enum FaceFraming {
    GOOD("Hold still"),
    NOBODY("I see no face. Stand about a metre in front of me and look at me"),
    SEVERAL("I see more than one face. Only you should be in front of me"),
    CUT_AT_TOP("The top of your face is cut off. Step further back, or ask the operator to tilt my head up"),
    CUT_AT_BOTTOM("The bottom of your face is cut off. Step further back, or ask the operator to tilt my head down"),
    CUT_AT_SIDE("Your face is at the side of the picture. Move to the middle, straight in front of me");

    /** The vision service refuses to save a face closer than this to the border of its picture. */
    private static final int EDGE_PIXELS = 20;

    private final String advice;

    FaceFraming(String advice) {
        this.advice = advice;
    }

    /** Written for the person standing in front of the robot. */
    public String advice() {
        return advice;
    }

    /**
     * @param faceCount number of faces seen
     * @param firstFace left, top, right and bottom of the first face, ignored unless there is exactly one
     */
    public static FaceFraming of(int faceCount, float[] firstFace, int pictureWidth, int pictureHeight) {
        if (faceCount != 1) {
            return faceCount == 0 ? NOBODY : SEVERAL;
        }
        double[] pixels = PhotoCrop.inPixels(firstFace, pictureWidth, pictureHeight);
        if (pixels[1] < EDGE_PIXELS) {
            return CUT_AT_TOP;
        }
        if (pixels[3] > pictureHeight - EDGE_PIXELS) {
            return CUT_AT_BOTTOM;
        }
        boolean isAtSide = pixels[0] < EDGE_PIXELS || pixels[2] > pictureWidth - EDGE_PIXELS;
        return isAtSide ? CUT_AT_SIDE : GOOD;
    }
}
