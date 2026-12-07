package com.ctos.buddy.link.follow;

import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps hold of one person from picture to picture. Only their face says who they are. Between two
 * sightings of it their body is followed, which also works when they walk away, but a body carries no
 * identity: it is given up as soon as it could be somebody else's. Not thread safe.
 */
final class TargetLock {
    /** Matches of the face needed before the robot moves, one can be a mistake. */
    static final int MATCHES_TO_LOCK = 2;
    /** How long a body is followed after the face was last matched. */
    static final long BODY_ONLY_MS = 60_000;
    /** A body missing from the pictures for longer is not picked up again. */
    static final long BODY_GAP_MS = 4_000;
    /** Less overlap than this between two pictures and it is not the same body. */
    private static final double SAME_BODY_OVERLAP = 0.3;
    /** A body that moved further than overlap allows is still the same within this many of its widths. */
    private static final double SAME_BODY_REACH = 0.8;
    /** Heights differing by a larger factor belong to people at different distances. */
    private static final double SAME_SIZE_FACTOR = 1.35;
    /** Another body overlapping this much could be mistaken for the followed one. */
    private static final double CROWDING_OVERLAP = 0.15;
    /** Part of a body, from its top, in which its face can be. */
    private static final float HEAD_PART = 0.5f;
    private static final float ABOVE_BODY = 0.1f;

    private final String personId;
    private int matches;
    private long matchedAt;
    private FaceBox body;
    private long bodySeenAt;

    TargetLock(String personId) {
        this.personId = personId;
    }

    /**
     * @param turnedDegrees how far the robot turned to the left since the previous picture
     * @return where the person is, or null when they cannot be told apart in this picture
     */
    Target find(List<FaceTag> faces, List<FaceBox> bodies, double turnedDegrees, long now) {
        shiftBody(turnedDegrees);
        FaceTag face = faceOfPerson(faces);
        if (face != null) {
            return seeFace(face, bodies, now);
        }
        boolean isRecentlyMatched = matches >= MATCHES_TO_LOCK && now - matchedAt <= BODY_ONLY_MS;
        if (body == null || !isRecentlyMatched) {
            return null;
        }
        return followBody(faces, bodies, now);
    }

    private Target seeFace(FaceTag face, List<FaceBox> bodies, long now) {
        if (face.isMatchedNow()) {
            matches++;
            matchedAt = now;
        }
        FaceBox underFace = bodyOf(face.box, bodies);
        if (underFace != null) {
            body = underFace;
            bodySeenAt = now;
        } else if (now - bodySeenAt > BODY_GAP_MS) {
            body = null;
        }
        // Otherwise one missed detection would leave nothing to follow when they turn around.
        return matches >= MATCHES_TO_LOCK ? CameraView.fromFace(face.box) : null;
    }

    private Target followBody(List<FaceTag> faces, List<FaceBox> bodies, long now) {
        if (now - bodySeenAt > BODY_GAP_MS) {
            body = null;
            return null;
        }
        List<FaceBox> candidates = new ArrayList<>();
        int contenders = 0;
        for (FaceBox seen : bodies) {
            if (!isSameSize(body, seen)) {
                continue; // somebody passing nearer or further away
            }
            boolean isContinuation = body.overlapWith(seen) >= SAME_BODY_OVERLAP || isWithinReach(body, seen);
            if (isContinuation) {
                candidates.add(seen);
            }
            if (isContinuation || body.overlapWith(seen) >= CROWDING_OVERLAP) {
                contenders++;
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        if (contenders > 1 || isSomebodyElse(candidates.get(0), faces)) {
            body = null; // only the face can say again which one it is
            return null;
        }
        body = candidates.get(0);
        bodySeenAt = now;
        return CameraView.fromBody(body);
    }

    private static boolean isSameSize(FaceBox body, FaceBox other) {
        double ratio = (other.bottom - other.top) / (double) (body.bottom - body.top);
        return ratio <= SAME_SIZE_FACTOR && ratio >= 1 / SAME_SIZE_FACTOR;
    }

    private static boolean isWithinReach(FaceBox body, FaceBox other) {
        double moved = Math.abs((other.left + other.right) - (body.left + body.right)) / 2;
        return moved <= SAME_BODY_REACH * (body.right - body.left);
    }

    /** Turning left moves everything in the picture to the right. */
    private void shiftBody(double turnedDegrees) {
        if (body != null) {
            float shift = (float) (turnedDegrees / CameraView.HORIZONTAL_FIELD_DEGREES);
            body = new FaceBox(body.left + shift, body.top, body.right + shift, body.bottom);
        }
    }

    private FaceTag faceOfPerson(List<FaceTag> faces) {
        for (FaceTag face : faces) {
            if (face.isKnown() && face.person.id.equals(personId)) {
                return face;
            }
        }
        return null;
    }

    private boolean isSomebodyElse(FaceBox candidate, List<FaceTag> faces) {
        for (FaceTag face : faces) {
            if (face.isKnown() && !face.person.id.equals(personId) && isHeadOf(candidate, face.box)) {
                return true;
            }
        }
        return false;
    }

    /** The body this face belongs to, the most centred one under it, or null. */
    private static FaceBox bodyOf(FaceBox face, List<FaceBox> bodies) {
        FaceBox best = null;
        for (FaceBox candidate : bodies) {
            if (isHeadOf(candidate, face) && (best == null || offCentre(candidate, face) < offCentre(best, face))) {
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isHeadOf(FaceBox body, FaceBox face) {
        float x = (face.left + face.right) / 2;
        float y = (face.top + face.bottom) / 2;
        float lowest = body.top + HEAD_PART * (body.bottom - body.top);
        return x >= body.left && x <= body.right && y >= body.top - ABOVE_BODY && y <= lowest;
    }

    private static float offCentre(FaceBox body, FaceBox face) {
        return Math.abs((body.left + body.right) - (face.left + face.right));
    }
}
