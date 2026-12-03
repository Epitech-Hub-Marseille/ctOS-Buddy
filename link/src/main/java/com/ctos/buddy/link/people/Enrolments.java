package com.ctos.buddy.link.people;

import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Asks for consent on the robot screen and takes a face only after the person accepted there.
 * One question at a time, and an unanswered one goes away.
 */
public final class Enrolments {
    public static final long CONSENT_TIMEOUT_MS = 120_000;
    /** How long the screen keeps showing how an enrolment ended. */
    public static final long RESULT_SHOWN_MS = 20_000;
    public static final String ACCEPTED = "accepted";
    public static final String DECLINED = "declined";
    public static final String FAILED = "failed";
    /** Longest photo the contract accepts, in base64 characters. */
    public static final int MAX_PHOTO_CHARS = 40_000;

    public interface Listener {
        /** The question to put on the screen, or null to take it away. */
        void onQuestion(EnrolmentRequest question);

        /** The steps of an accepted enrolment to put on the screen, or null to take them away. */
        void onProgress(EnrolmentProgress progress);

        /** Whole camera pictures of a face just saved, only for a person who was told the server learns it. */
        void onSamples(String personId, List<byte[]> pictures);

        /** @param photo base64 JPEG when accepted, otherwise null */
        void onAnswer(String personId, String outcome, String photo, String message);
    }

    private final PeopleRegistry registry;
    private final Supplier<FaceDatabase> faces;
    private final Executor worker;
    private final Listener listener;
    private EnrolmentRequest question;
    private long askedAt;
    private EnrolmentProgress progress;
    /** When the first check saw the result, 0 until then. */
    private long resultSeenAt;

    /** @param faces returns the face database, or null while the robot cannot use its camera */
    public Enrolments(PeopleRegistry registry, Supplier<FaceDatabase> faces, Executor worker, Listener listener) {
        this.registry = registry;
        this.faces = faces;
        this.worker = worker;
        this.listener = listener;
    }

    public synchronized void ask(EnrolmentRequest request, long now) {
        if (isBusy()) {
            listener.onAnswer(request.personId, FAILED, null, "The robot is already enrolling somebody else");
            return;
        }
        if (faces.get() == null) {
            listener.onAnswer(request.personId, FAILED, null, "The robot cannot ask now, its screen or camera is not available");
            return;
        }
        dismiss();
        question = request;
        askedAt = now;
        listener.onQuestion(request);
    }

    /** The person pressed Accept on the robot, for the question about this id. */
    public void accept(String personId) {
        EnrolmentRequest accepted = close(personId);
        if (accepted != null) {
            show(EnrolmentProgress.running(accepted.name, EnrolmentProgress.Step.CAMERA, "One moment, keep still", 0));
            worker.execute(() -> takeFace(accepted));
        }
    }

    /** The person pressed Decline on the robot. */
    public void decline(String personId) {
        EnrolmentRequest declined = close(personId);
        if (declined != null) {
            listener.onAnswer(declined.personId, DECLINED, null, null);
        }
    }

    public synchronized void tick(long now) {
        expireResult(now);
        if (question != null && now - askedAt >= CONSENT_TIMEOUT_MS) {
            listener.onAnswer(close().personId, FAILED, null, "Nobody answered on the robot");
        }
    }

    /** Drops the question without an answer, for when the server cannot be told. */
    public synchronized void cancel() {
        close();
    }

    /** True from the question until the face is saved or given up. */
    public synchronized boolean isBusy() {
        return question != null || progress != null && !progress.isOver();
    }

    /** Takes a result off the screen. A running enrolment stays. */
    public synchronized void dismiss() {
        if (progress != null && progress.isOver()) {
            show(null);
        }
    }

    private void expireResult(long now) {
        if (progress == null || !progress.isOver()) {
            return;
        }
        if (resultSeenAt == 0) {
            resultSeenAt = now;
        } else if (now - resultSeenAt >= RESULT_SHOWN_MS) {
            dismiss();
        }
    }

    private synchronized void show(EnrolmentProgress next) {
        progress = next;
        resultSeenAt = 0;
        listener.onProgress(next);
    }

    /** Closes the question only if it is still the one the button belonged to. */
    private synchronized EnrolmentRequest close(String personId) {
        return question != null && question.personId.equals(personId) ? close() : null;
    }

    private synchronized EnrolmentRequest close() {
        EnrolmentRequest closed = question;
        if (closed != null) {
            question = null;
            listener.onQuestion(null);
        }
        return closed;
    }

    private void takeFace(EnrolmentRequest request) {
        FaceDatabase database = faces.get();
        if (database == null) {
            fail(request, "The camera is not available");
            return;
        }
        // Remembered first, so a clean-up running meanwhile does not remove the new face.
        registry.remember(request);
        int earlierPictures;
        try {
            earlierPictures = SavedPictures.count(database, request.personId);
        } catch (FaceException error) {
            fail(request, error.getMessage());
            return;
        }
        try {
            LearnedFace face = database.learn(request.personId,
                    (step, instruction, secondsLeft) ->
                            show(EnrolmentProgress.running(request.name, step, instruction, secondsLeft)));
            keep(database, request, face, earlierPictures);
        } catch (FaceException error) {
            fail(request, error.getMessage() + discardNewPictures(database, request.personId, earlierPictures));
        }
    }

    private void keep(FaceDatabase database, EnrolmentRequest request, LearnedFace face, int earlierPictures) {
        // Again: the server's list with this person only arrives after the answer below.
        registry.remember(request);
        String leftOver = null;
        try {
            SavedPictures.removeOldest(database, request.personId, earlierPictures);
        } catch (FaceException error) {
            leftOver = "Older pictures are still stored: " + error.getMessage();
        }
        String photo = Base64.getEncoder().encodeToString(face.photo);
        show(current(request).done());
        if (request.isServerRecognised) {
            // Before the answer: the server keeps what it learned once it hears that the person accepted.
            listener.onSamples(request.personId, face.samples);
        }
        listener.onAnswer(request.personId, ACCEPTED, photo.length() <= MAX_PHOTO_CHARS ? photo : null, leftOver);
    }

    /** @return what to add to the reason of the failure, empty when everything new was removed */
    private static String discardNewPictures(FaceDatabase database, String label, int earlierPictures) {
        try {
            SavedPictures.removeNewest(database, label, earlierPictures);
            return "";
        } catch (FaceException error) {
            return ". Some pictures could not be removed yet (" + error.getMessage() + ")";
        }
    }

    private void fail(EnrolmentRequest request, String reason) {
        show(current(request).failed(reason));
        listener.onAnswer(request.personId, FAILED, null, reason);
    }

    private synchronized EnrolmentProgress current(EnrolmentRequest request) {
        return progress != null ? progress
                : EnrolmentProgress.running(request.name, EnrolmentProgress.Step.CAMERA, "", 0);
    }
}
