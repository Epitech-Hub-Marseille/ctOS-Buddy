package com.ctos.buddy.app;

import android.graphics.Bitmap;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;
import java.util.ArrayList;
import java.util.List;

/** What the recognition view shows right now. The picture stays on the robot unless someone watches. */
final class RecognitionFrame {
    /** Null until the camera delivered its first picture. */
    final Bitmap picture;
    final List<FaceTag> tags;
    /** Who started the view from the console, null when it was started on the robot. */
    final String operator;
    /** Who the robot follows, null when it follows nobody. */
    final String followedName;
    /** Where the followed person is, null when not seen. */
    final FaceBox followedBox;

    RecognitionFrame(Bitmap picture, List<FaceTag> tags, String operator, String followedName, FaceBox followedBox) {
        this.picture = picture;
        this.tags = tags;
        this.operator = operator;
        this.followedName = followedName;
        this.followedBox = followedBox;
    }

    /** The view before its first picture. */
    static RecognitionFrame starting(String operator) {
        return new RecognitionFrame(null, new ArrayList<>(), operator, null, null);
    }
}
