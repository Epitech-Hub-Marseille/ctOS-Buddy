package com.ctos.buddy.app;

import android.graphics.Bitmap;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;
import java.util.ArrayList;
import java.util.List;

/** What the recognition view shows right now. The picture stays on the robot unless someone watches. */
final class RecognitionFrame {
    /** Null while the camera is shown live behind the overlay, and until the first picture. */
    final Bitmap picture;
    final List<FaceTag> tags;
    /** Who started the view from the console, null when it was started on the robot. */
    final String operator;
    /** Who the robot follows, null when it follows nobody. */
    final String followedName;
    /** Where the followed person is, null when not seen. */
    final FaceBox followedBox;

    /** True when the screen shows the camera itself and this frame only marks it. */
    final boolean isLive;
    /** True when the server did not answer the last look, so nobody can be named. */
    final boolean isServerSilent;

    RecognitionFrame(Bitmap picture, List<FaceTag> tags, String operator, String followedName, FaceBox followedBox) {
        this.picture = picture;
        this.tags = tags;
        this.operator = operator;
        this.followedName = followedName;
        this.followedBox = followedBox;
        isLive = false;
        isServerSilent = false;
    }

    private RecognitionFrame(List<FaceTag> tags, String operator, boolean isServerSilent) {
        picture = null;
        this.tags = tags;
        this.operator = operator;
        followedName = null;
        followedBox = null;
        isLive = true;
        this.isServerSilent = isServerSilent;
    }

    static RecognitionFrame live(List<FaceTag> tags, String operator, boolean isServerSilent) {
        return new RecognitionFrame(tags, operator, isServerSilent);
    }

    /** The view before its first picture. */
    static RecognitionFrame starting(String operator) {
        return new RecognitionFrame(null, new ArrayList<>(), operator, null, null);
    }
}
