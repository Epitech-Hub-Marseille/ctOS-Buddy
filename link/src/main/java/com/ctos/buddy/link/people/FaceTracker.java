package com.ctos.buddy.link.people;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Follows faces from one picture to the next. One picture in several scores too low to name a face,
 * through blur or a turned head, so a name stays on its face for a moment after the last good score.
 * Not thread safe.
 */
public final class FaceTracker {
    static final long NAME_HELD_MS = 3_000;
    /** Comparing a face costs far more than locating it, so a face is not compared in every picture. */
    static final long NAMED_RECHECK_MS = 1_500;
    static final long UNNAMED_RECHECK_MS = 500;
    /** Less overlap than this between two pictures and the box is taken for another face. */
    private static final double SAME_FACE_OVERLAP = 0.2;

    private final PeopleRegistry registry;
    private List<Track> tracks = new ArrayList<>();

    public FaceTracker(PeopleRegistry registry) {
        this.registry = registry;
    }

    /** Whether a face located here should be compared now, or can keep what it already has. */
    public boolean needsComparison(FaceBox box, long now) {
        Track track = takeClosest(new ArrayList<>(tracks), box);
        if (track == null) {
            return true;
        }
        long recheckAfter = track.personId != null ? NAMED_RECHECK_MS : UNNAMED_RECHECK_MS;
        return now - track.comparedAt >= recheckAfter;
    }

    /** @return one tag per face of this picture, a person is named on one face at most */
    public List<FaceTag> update(List<FaceObservation> seen, long now) {
        List<FaceObservation> bestFirst = new ArrayList<>(seen);
        bestFirst.sort(Comparator.comparingDouble(FaceTracker::scoreOf).reversed());
        List<Track> unmatched = new ArrayList<>(tracks);
        List<Track> next = new ArrayList<>();
        List<FaceTag> tags = new ArrayList<>();
        Set<String> named = new HashSet<>();
        for (FaceObservation face : bestFirst) {
            Track track = follow(face, takeClosest(unmatched, face.box), now);
            Person person = track.personId == null || named.contains(track.personId) ? null : registry.find(track.personId);
            if (person != null) {
                named.add(person.id);
            }
            next.add(track);
            boolean isMatchedNow = person != null && face.sighting != null && track.namedAt == now;
            tags.add(new FaceTag(face.box, person, isMatchedNow));
        }
        tracks = next;
        return tags;
    }

    private static double scoreOf(FaceObservation face) {
        return face.sighting != null ? face.sighting.score : -1;
    }

    private Track follow(FaceObservation face, Track previous, long now) {
        if (face.sighting == null) {
            return previous != null ? previous.movedTo(face.box) : new Track(face.box, null, 0, 0);
        }
        Person recognised = registry.recognise(face.sighting);
        if (recognised != null) {
            return new Track(face.box, recognised.id, now, now);
        }
        if (previous != null && previous.personId != null && now - previous.namedAt < NAME_HELD_MS) {
            return new Track(face.box, previous.personId, previous.namedAt, now);
        }
        return new Track(face.box, null, 0, now);
    }

    private static Track takeClosest(List<Track> candidates, FaceBox box) {
        Track closest = null;
        double bestOverlap = SAME_FACE_OVERLAP;
        for (Track track : candidates) {
            double overlap = track.box.overlapWith(box);
            if (overlap > bestOverlap) {
                closest = track;
                bestOverlap = overlap;
            }
        }
        candidates.remove(closest);
        return closest;
    }

    private static final class Track {
        private final FaceBox box;
        private final String personId;
        private final long namedAt;
        private final long comparedAt;

        Track(FaceBox box, String personId, long namedAt, long comparedAt) {
            this.box = box;
            this.personId = personId;
            this.namedAt = namedAt;
            this.comparedAt = comparedAt;
        }

        Track movedTo(FaceBox newBox) {
            return new Track(newBox, personId, namedAt, comparedAt);
        }
    }
}
