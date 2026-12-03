package com.ctos.buddy.link.people;

import java.util.Collections;
import java.util.List;

/** Result of an enrolment on the robot. */
public final class LearnedFace {
    /** JPEG of the face, for the list in the console. */
    public final byte[] photo;

    /** Whole camera pictures taken along the way, see FaceCamera.wholePicture. */
    public final List<byte[]> samples;

    public LearnedFace(byte[] photo) {
        this(photo, Collections.emptyList());
    }

    public LearnedFace(byte[] photo, List<byte[]> samples) {
        this.photo = photo;
        this.samples = samples;
    }
}
