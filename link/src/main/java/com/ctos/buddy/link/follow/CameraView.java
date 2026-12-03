package com.ctos.buddy.link.follow;

import com.ctos.buddy.link.people.FaceBox;

/**
 * Turns boxes in the wide camera picture into angles and distances. The camera does not report its
 * field of view; these figures follow from its 3.57 mm lens and an assumed sensor 4.7 mm wide, and
 * the sizes of a face and a body are those of an average adult. All distances are estimates.
 */
final class CameraView {
    static final double HORIZONTAL_FIELD_DEGREES = 67;
    private static final double VERTICAL_FIELD_DEGREES = 53;
    private static final double FACE_HEIGHT_METERS = 0.2;
    private static final double BODY_WIDTH_METERS = 0.5;

    private CameraView() {
    }

    static Target fromFace(FaceBox face) {
        double distance = FACE_HEIGHT_METERS / ((face.bottom - face.top) * span(VERTICAL_FIELD_DEGREES));
        return new Target(face, bearingDegrees(face), distance);
    }

    static Target fromBody(FaceBox body) {
        double distance = BODY_WIDTH_METERS / ((body.right - body.left) * span(HORIZONTAL_FIELD_DEGREES));
        return new Target(body, bearingDegrees(body), distance);
    }

    private static double bearingDegrees(FaceBox box) {
        double fromCentre = (box.left + box.right) / 2 - 0.5;
        return Math.toDegrees(Math.atan(fromCentre * span(HORIZONTAL_FIELD_DEGREES)));
    }

    /** Width of the picture at one metre, for a field of view. */
    private static double span(double fieldDegrees) {
        return 2 * Math.tan(Math.toRadians(fieldDegrees / 2));
    }
}
