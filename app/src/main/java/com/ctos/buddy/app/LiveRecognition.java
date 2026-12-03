package com.ctos.buddy.app;

import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.link.follow.Follow;
import com.ctos.buddy.link.people.CentralFaces;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceException;
import com.ctos.buddy.link.people.FaceObservation;
import com.ctos.buddy.link.people.FaceTag;
import com.ctos.buddy.link.people.FaceTracker;
import com.ctos.buddy.link.people.PeopleRegistry;
import com.ctos.buddy.link.people.Sighting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * One run of the recognition view. A look takes the vision service of the robot a good part of a
 * second when the server does not recognise for it, so faces are located and compared on this thread while PictureStream keeps the picture
 * moving with the latest names. The caller must hold the camera.
 */
final class LiveRecognition {
    private static final String TAG = "LiveRecognition";
    /** Leaves the vision service time to hand out pictures. */
    private static final long LOOK_PAUSE_MS = 150;
    /** While following, the robot moves on what is seen, so it looks again sooner. */
    private static final long FOLLOWING_PAUSE_MS = 30;
    private static final long SCORE_LOG_MS = 2_000;

    private final PeopleRegistry registry;
    private final AtomicReference<List<FaceTag>> tags = new AtomicReference<>(Collections.emptyList());
    private final Follow follow;
    private final CentralFaces central;
    private long scoresLoggedAt;
    private long followLoggedAt;

    LiveRecognition(PeopleRegistry registry, Follow follow, CentralFaces central) {
        this.registry = registry;
        this.follow = follow;
        this.central = central;
    }

    /** The faces as last seen, for an operator who asks who is there. */
    List<FaceTag> latest() {
        return tags.get();
    }

    /** Returns when the view is no longer wanted, or the app left the screen. */
    void run(CameraStreamer stream, String operator, BooleanSupplier isWanted) throws FaceException {
        BuddyFaces faces = new BuddyFaces(central);
        faces.startCamera();
        BooleanSupplier isRunning = () -> isWanted.getAsBoolean() && RobotHost.current() != null;
        PictureStream pictures = new PictureStream(stream, operator, tags, follow, isRunning);
        pictures.start();
        try {
            recognise(faces, isRunning);
        } finally {
            pictures.stop();
            tags.set(Collections.emptyList());
        }
    }

    private void recognise(BuddyFaces faces, BooleanSupplier isRunning) throws FaceException {
        FaceTracker tracker = new FaceTracker(registry);
        while (isRunning.getAsBoolean()) {
            long now = SystemClock.elapsedRealtime();
            long takenAt = System.currentTimeMillis();
            List<FaceObservation> seen = faces.observe(box -> tracker.needsComparison(box, now));
            tags.set(tracker.update(seen, now));
            logScores(seen, now);
            boolean isFollowing = follow.isActive();
            if (isFollowing) {
                showToFollow(faces, takenAt, now);
            }
            BuddyFaces.pause(isFollowing ? FOLLOWING_PAUSE_MS : LOOK_PAUSE_MS);
        }
    }

    private void showToFollow(BuddyFaces faces, long takenAt, long now) throws FaceException {
        List<FaceBox> bodies = faces.bodies();
        follow.observe(tags.get(), bodies, takenAt);
        if (now - followLoggedAt >= SCORE_LOG_MS) {
            // A look slower than a second is too old to drive on, so its length has to be visible.
            Log.i(TAG, "follow look took " + (System.currentTimeMillis() - takenAt) + " ms, " + bodies.size()
                    + " bodies, target " + (follow.targetBox() != null ? "seen" : "not seen"));
            followLoggedAt = now;
        }
    }

    /** The scores are what the match threshold has to be tuned against. */
    private void logScores(List<FaceObservation> seen, long now) {
        StringBuilder line = new StringBuilder("closest saved faces:");
        List<Sighting> compared = new ArrayList<>();
        for (FaceObservation face : seen) {
            if (face.sighting != null) {
                compared.add(face.sighting);
            }
        }
        if (compared.isEmpty() || now - scoresLoggedAt < SCORE_LOG_MS) {
            return;
        }
        for (Sighting sighting : compared) {
            line.append(String.format(Locale.ROOT, " %s %.2f", sighting.label, sighting.score));
        }
        Log.i(TAG, line.toString());
        scoresLoggedAt = now;
    }
}
