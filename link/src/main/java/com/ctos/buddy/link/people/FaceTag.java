package com.ctos.buddy.link.people;

/** What to draw at one face of the recognition view. */
public final class FaceTag {
    public final FaceBox box;
    /** Null when the face is not recognised. */
    public final Person person;

    private final boolean isMatchedNow;

    FaceTag(FaceBox box, Person person) {
        this(box, person, false);
    }

    public FaceTag(FaceBox box, Person person, boolean isMatchedNow) {
        this.box = box;
        this.person = person;
        this.isMatchedNow = isMatchedNow;
    }

    /** True when the face was compared in this picture and matched, not only carried over from an earlier one. */
    public boolean isMatchedNow() {
        return isMatchedNow;
    }

    public boolean isKnown() {
        return person != null;
    }

    public String title() {
        return person != null ? person.name : "Unknown";
    }

    /** Empty for an unknown face. */
    public String subtitle() {
        return person != null ? person.role : "";
    }
}
