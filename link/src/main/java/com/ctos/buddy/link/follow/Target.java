package com.ctos.buddy.link.follow;

import com.ctos.buddy.link.people.FaceBox;

/** Where the followed person is, as seen in one picture. */
public final class Target {
    /** Their face, or their body when the face cannot be seen. */
    public final FaceBox box;
    /** Angle from straight ahead, positive to the robot's right. */
    final double bearingDegrees;
    /** A rough estimate from the size of the box. */
    final double distanceMeters;

    Target(FaceBox box, double bearingDegrees, double distanceMeters) {
        this.box = box;
        this.bearingDegrees = bearingDegrees;
        this.distanceMeters = distanceMeters;
    }
}
