package com.ctos.buddy.link.people;

/** One face found in one camera picture, and the closest saved face when it was compared. */
public final class FaceObservation {
    public final FaceBox box;
    /** Null when the face was only located this time, see FaceTracker.needsComparison. */
    public final Sighting sighting;

    public FaceObservation(FaceBox box, Sighting sighting) {
        this.box = box;
        this.sighting = sighting;
    }
}
