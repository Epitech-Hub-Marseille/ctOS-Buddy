package com.ctos.buddy.link.people;

/** One face in front of the camera, with the closest saved face. */
public final class Sighting {
    public final String label;
    /** Cosine similarity with that saved face, higher is more alike. */
    public final double score;

    public Sighting(String label, double score) {
        this.label = label;
        this.score = score;
    }
}
