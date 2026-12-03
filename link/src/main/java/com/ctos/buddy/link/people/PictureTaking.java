package com.ctos.buddy.link.people;

import java.util.ArrayList;
import java.util.List;

/**
 * Takes several pictures of one face, from the front and from slightly different angles. The
 * recogniser compares a face with every saved picture and keeps the closest, so each angle saved is
 * one more way to be recognised. The camera cannot tell how far a head is turned: the person is
 * asked, given a moment, and the next usable picture is taken.
 */
public final class PictureTaking {
    /** In the order asked. The first one is also the photo shown in the console. */
    enum Pose {
        FRONT("Look straight at me"),
        LEFT("Turn your head a little to your left"),
        RIGHT("Turn your head a little to your right"),
        UP("Lift your chin a little"),
        DOWN("Lower your chin a little"),
        FURTHER("Look straight at me again, from one step further back");

        private final String request;

        Pose(String request) {
            this.request = request;
        }
    }

    /** Fewer pictures than this recognise too poorly to be worth keeping. */
    static final int MIN_PICTURES = 3;
    /** Right after pressing Accept a person is still too close to the screen for the camera. */
    static final long STEP_BACK_MS = 4_000;
    static final long CHANGE_POSE_MS = 3_000;
    static final long FIRST_WINDOW_MS = 25_000;
    /** A pose that does not work out in this time is skipped. */
    static final long NEXT_WINDOW_MS = 10_000;
    private static final long LOOK_PAUSE_MS = 100;
    private static final long SECOND_MS = 1_000;

    private final FaceCamera camera;
    private final FaceDatabase.Guide guide;
    private final List<byte[]> samples = new ArrayList<>();
    private String lastProblem = FaceFraming.NOBODY.advice();

    public PictureTaking(FaceCamera camera, FaceDatabase.Guide guide) {
        this.camera = camera;
        this.guide = guide;
    }

    public LearnedFace take(String label) throws FaceException {
        getReady("Step back and put your face in the outline", STEP_BACK_MS);
        byte[] photo = takeFront(label);
        int taken = 1;
        Pose[] poses = Pose.values();
        for (int index = 1; index < poses.length; index++) {
            String request = numbered(poses[index]);
            getReady(request, CHANGE_POSE_MS);
            if (savePicture(label, request, NEXT_WINDOW_MS)) {
                taken++;
            }
        }
        if (taken < MIN_PICTURES) {
            throw new FaceException("Only " + taken + " of " + poses.length + " pictures could be taken. " + lastProblem);
        }
        guide.show(EnrolmentProgress.Step.SAVE, "Saving " + taken + " pictures of your face", 0);
        return new LearnedFace(photo, samples);
    }

    /** Waits for a good front picture, photographs it and saves it. */
    private byte[] takeFront(String label) throws FaceException {
        long deadline = camera.now() + FIRST_WINDOW_MS;
        String request = numbered(Pose.FRONT);
        while (camera.now() < deadline) {
            if (seesGoodFace(request, deadline)) {
                byte[] photo = camera.photograph();
                if (trySave(label)) {
                    return photo;
                }
            }
            camera.pause(LOOK_PAUSE_MS);
        }
        throw new FaceException("Time ran out. " + lastProblem);
    }

    private boolean savePicture(String label, String request, long window) throws FaceException {
        long deadline = camera.now() + window;
        while (camera.now() < deadline) {
            if (seesGoodFace(request, deadline) && trySave(label)) {
                return true;
            }
            camera.pause(LOOK_PAUSE_MS);
        }
        return false;
    }

    private boolean seesGoodFace(String request, long deadline) throws FaceException {
        FaceFraming framing = camera.look();
        if (framing != FaceFraming.GOOD) {
            lastProblem = framing.advice();
        }
        String instruction = framing == FaceFraming.GOOD ? request : request + ". " + framing.advice();
        guide.show(EnrolmentProgress.Step.FACE, instruction, secondsUntil(deadline));
        return framing == FaceFraming.GOOD;
    }

    /** The vision service can refuse a picture that looked fine, the next one is tried then. */
    private boolean trySave(String label) throws FaceException {
        try {
            camera.save(label);
            keepSample();
            return true;
        } catch (FaceException refused) {
            lastProblem = refused.getMessage();
            return false;
        }
    }

    private void keepSample() {
        byte[] picture = camera.wholePicture();
        if (picture != null) {
            samples.add(picture);
        }
    }

    /** Shows what to do next and counts down, with the camera picture running. */
    private void getReady(String request, long duration) throws FaceException {
        long deadline = camera.now() + duration;
        while (camera.now() < deadline) {
            camera.look();
            guide.show(EnrolmentProgress.Step.FACE, request, secondsUntil(deadline));
            camera.pause(LOOK_PAUSE_MS);
        }
    }

    private static String numbered(Pose pose) {
        return "Picture " + (pose.ordinal() + 1) + " of " + Pose.values().length + ": " + pose.request;
    }

    private int secondsUntil(long deadline) {
        return (int) Math.max(1, (deadline - camera.now() + SECOND_MS - 1) / SECOND_MS);
    }
}
