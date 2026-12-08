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
 * One run of the recognition view. The server recognises the faces in pictures taken from the video,
 * which keeps its rate. While following, the robot needs its vision service to find bodies, so the
 * camera goes to it and PictureStream shows its pictures instead.
 */
final class LiveRecognition {
    private static final String TAG = "LiveRecognition";
    /** Leaves the vision service time to hand out pictures. */
    private static final long LOOK_PAUSE_MS = 150;
    /** While following, the robot moves on what is seen, so it looks again sooner. */
    private static final long FOLLOWING_PAUSE_MS = 30;
    private static final long SCORE_LOG_MS = 2_000;
    /** Between two looks at the video: each sends about 100 KB beside it. */
    private static final long VIDEO_PAUSE_MS = 400;
    private static final long SILENT_PAUSE_MS = 1_000;
    private static final int SINGLE_LOOK_ATTEMPTS = 5;

    private final PeopleRegistry registry;
    private final AtomicReference<List<FaceTag>> tags = new AtomicReference<>(Collections.emptyList());
    private final Follow follow;
    private final CentralFaces central;
    private final VideoRecognition video;
    private long scoresLoggedAt;
    private long followLoggedAt;

    LiveRecognition(PeopleRegistry registry, Follow follow, CentralFaces central) {
        this.registry = registry;
        this.follow = follow;
        this.central = central;
        video = new VideoRecognition(central);
    }

    /** The faces as last seen, for an operator who asks who is there. */
    List<FaceTag> latest() {
        return tags.get();
    }

    /** Returns when the view is no longer wanted, or the app left the screen. */
    void run(CameraStreamer stream, String operator, BooleanSupplier isWanted) throws FaceException {
        BooleanSupplier isRunning = () -> isWanted.getAsBoolean() && RobotHost.current() != null;
        try {
            while (isRunning.getAsBoolean()) {
                if (follow.isActive()) {
                    CameraLoan.use(stream, () -> {
                        runOnVisionCamera(stream, operator, () -> isRunning.getAsBoolean() && follow.isActive());
                        return null;
                    });
                } else {
                    runOnVideo(stream, operator, () -> isRunning.getAsBoolean() && !follow.isActive());
                }
            }
        } finally {
            tags.set(Collections.emptyList());
        }
    }

    /** One look at the video for an operator who asks who is there, without the view on the screen. */
    List<FaceTag> lookOnce(CameraStreamer stream) throws FaceException {
        LinkStatusStore status = LinkStatusStore.get();
        stream.setRecognising(true);
        status.setFacesActive(true);
        try {
            for (int attempt = 0; attempt < SINGLE_LOOK_ATTEMPTS; attempt++) {
                List<FaceObservation> seen = video.look();
                if (seen != null && !seen.isEmpty()) {
                    return new FaceTracker(registry).update(seen, SystemClock.elapsedRealtime());
                }
                BuddyFaces.pause(VIDEO_PAUSE_MS);
            }
            return Collections.emptyList();
        } finally {
            status.setFacesActive(false);
            stream.setRecognising(false);
        }
    }

    private void runOnVideo(CameraStreamer stream, String operator, BooleanSupplier isRunning) throws FaceException {
        LinkStatusStore status = LinkStatusStore.get();
        FaceTracker tracker = new FaceTracker(registry);
        stream.setRecognising(true);
        status.setFacesActive(true);
        try {
            while (isRunning.getAsBoolean()) {
                List<FaceObservation> seen = video.look();
                long now = SystemClock.elapsedRealtime();
                tags.set(tracker.update(seen != null ? seen : Collections.emptyList(), now));
                status.setRecognitionPicture(RecognitionFrame.live(tags.get(), operator, seen == null));
                if (seen != null) {
                    logScores(seen, now);
                }
                BuddyFaces.pause(seen != null ? VIDEO_PAUSE_MS : SILENT_PAUSE_MS);
            }
        } finally {
            status.setFacesActive(false);
            stream.setRecognising(false);
        }
    }

    private void runOnVisionCamera(CameraStreamer stream, String operator, BooleanSupplier isRunning)
            throws FaceException {
        BuddyFaces faces = new BuddyFaces(central);
        faces.startCamera();
        PictureStream pictures = new PictureStream(stream, operator, tags, follow, isRunning);
        pictures.start();
        try {
            recognise(faces, isRunning);
        } finally {
            pictures.stop();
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
