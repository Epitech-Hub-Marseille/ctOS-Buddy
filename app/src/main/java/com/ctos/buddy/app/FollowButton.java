package com.ctos.buddy.app;

import android.graphics.RectF;

/** A Follow button as drawn in the recognition view, in the pixels of the view. */
final class FollowButton {
    final String personId;
    final RectF bounds;

    FollowButton(String personId, RectF bounds) {
        this.personId = personId;
        this.bounds = bounds;
    }
}
