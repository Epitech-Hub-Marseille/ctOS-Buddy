package com.ctos.buddy.app;

import android.graphics.Bitmap;
import android.graphics.RectF;

/** One camera picture during an enrolment, shown on the robot screen only and never stored or sent. */
final class FacePreview {
    final Bitmap picture;
    /** The face found in it, as fractions of the picture. Null when there is not exactly one. */
    final RectF face;
    final boolean isFaceGood;

    FacePreview(Bitmap picture, RectF face, boolean isFaceGood) {
        this.picture = picture;
        this.face = face;
        this.isFaceGood = isFaceGood;
    }
}
