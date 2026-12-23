package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.content.Context;
import android.util.Log;
import com.ctos.buddy.link.CommandHandler;
import com.ctos.buddy.link.ControllerInfo;
import com.ctos.buddy.link.DriveSafety;
import com.ctos.buddy.link.people.CentralFaces;
import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.people.Enrolments;
import com.ctos.buddy.link.people.FaceDatabase;
import com.ctos.buddy.link.people.FaceException;
import com.ctos.buddy.link.people.LearnedFace;
import com.ctos.buddy.link.people.PeopleRegistry;
import com.ctos.buddy.link.people.RecognitionMode;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.people.ProfileCard;
import com.ctos.buddy.link.people.Sighting;
import com.ctos.buddy.link.sound.Effect;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Enrolment, recognition, following and forgetting of consenting people. Face work runs on one thread. */
final class PeopleFeature {
    private static final String TAG = "PeopleFeature";
    private static final String CAMERA_UNAVAILABLE =
            "The camera is not available, the app is paused or the robot is returning to base";
    /** How often, in checks of one second, faces of removed or expired people are looked for. */
    private static final int CHECKS_BETWEEN_CLEAN_UPS = 30;

    private final PeopleRegistry registry;
    private final Supplier<CameraStreamer> camera;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LinkStatusStore status = LinkStatusStore.get();
    private final Enrolments enrolments;
    private final RecognitionMode recognition = new RecognitionMode(new RecognitionRuns());
    private final LiveRecognition live;
    private final CentralFaces central;
    private final RobotSounds sounds;
    private final Following following;
    private volatile String supervisor;
    private int checksUntilCleanUp;

    /** @param camera the video stream that shares the camera, null before the link exists */
    PeopleFeature(Context context, Supplier<CameraStreamer> camera, DriveSafety wheels, CentralFaces central,
                  Enrolments.Listener answers) {
        this.camera = camera;
        this.central = central;
        sounds = RobotSounds.get(context);
        registry = new PeopleRegistry(new SavedPeople(context), System::currentTimeMillis);
        following = new Following(registry, wheels, sounds);
        live = new LiveRecognition(registry, following.follow, central);
        enrolments = new Enrolments(registry, this::availableFaces, worker, answers);
    }

    /** Drops the saved list, for when the robot leaves its server. The faces follow at the next clean-up. */
    static void forgetEveryone(Context context) {
        new PeopleRegistry(new SavedPeople(context), System::currentTimeMillis).forgetEveryone();
    }

    void ask(EnrolmentRequest request) {
        recognition.stop("An enrolment was asked for");
        enrolments.ask(request, System.currentTimeMillis());
    }

    void accept(String personId) {
        enrolments.accept(personId);
    }

    void decline(String personId) {
        enrolments.decline(personId);
    }

    void dismissResult() {
        enrolments.dismiss();
    }

    void cancelQuestion() {
        enrolments.cancel();
    }

    boolean isEnrolling() {
        return enrolments.isBusy();
    }

    void replace(List<Person> people) {
        registry.replace(people);
        worker.execute(this::cleanUp);
    }

    void addCard(String personId, ProfileCard card) {
        registry.addCard(personId, card);
    }

    void forgetEveryone() {
        registry.forgetEveryone();
        worker.execute(this::cleanUp);
    }

    /**
     * @param operator who asks from the console, null when asked on the robot
     * @return why the recognition view cannot start, or null when it was started
     */
    String startRecognition(String operator) {
        if (availableFaces() == null) {
            return CAMERA_UNAVAILABLE;
        }
        if (enrolments.isBusy()) {
            return "An enrolment is on the screen";
        }
        enrolments.dismiss();
        recognition.start(operator, System.currentTimeMillis());
        return null;
    }

    void stopRecognition(String reason) {
        recognition.stop(reason);
    }

    /** The last watcher of the camera left. */
    void onVideoStopped() {
        following.follow.stopIfSupervised("Nobody watches the camera any more");
        recognition.onVideoStopped();
    }

    boolean isRecognising() {
        return recognition.isActive();
    }

    /**
     * Follows an enrolled person while the operator watches. The recognition view is what looks, so
     * it is started with it, and ends with it when it was not on before.
     *
     * @return why following cannot start, or null when it started
     */
    String startFollowing(String personId, String session, String operator) {
        CameraStreamer stream = camera.get();
        if (stream == null || !stream.isRequested()) {
            return "Start the camera first, following needs somebody watching";
        }
        boolean wasRecognising = recognition.isActive();
        String refusal = startRecognition(operator);
        if (refusal != null) {
            return refusal;
        }
        Runnable endView = () -> {
            if (!wasRecognising) {
                recognition.stop("Following ended");
            }
        };
        following.setAfterwards(endView);
        refusal = following.follow.start(personId, session, System.currentTimeMillis());
        if (refusal != null) {
            following.setAfterwards(() -> {
            });
            endView.run();
            return refusal;
        }
        supervisor = operator;
        return null;
    }

    /**
     * Follows an enrolled person chosen in the recognition view on the robot screen. The view stays
     * open afterwards.
     *
     * @return why following cannot start, or null when it started
     */
    String startFollowingOnRobot(String personId) {
        if (!recognition.isActive()) {
            return "Open the recognition view first";
        }
        String refusal = following.follow.startOnRobot(personId, System.currentTimeMillis());
        if (refusal == null) {
            following.setAfterwards(() -> {
            });
        }
        return refusal;
    }

    void keepFollowing(String session) {
        following.follow.keep(session, System.currentTimeMillis());
    }

    void stopFollowing(String reason) {
        following.follow.stop(reason);
    }

    boolean isFollowing() {
        return following.follow.isActive();
    }

    /** A run asked for from the console belongs to that operator, it ends when they no longer hold control. */
    void onController(ControllerInfo controller) {
        if (!controller.active || !controller.userName.equals(supervisor)) {
            following.follow.stopIfSupervised("The operator no longer holds control");
        }
    }

    void addReadings(JsonObject metrics) {
        metrics.addProperty("recognition", recognition.isActive() ? "on" : "off");
        following.follow.addReadings(metrics);
    }

    void identify(CommandHandler.Completion completion) {
        if (recognition.isActive()) {
            completion.succeed(PeopleRegistry.describeTags(live.latest()));
            return;
        }
        worker.execute(() -> {
            FaceDatabase faces = availableFaces();
            if (faces == null) {
                completion.fail(CAMERA_UNAVAILABLE);
                return;
            }
            try {
                // The server recognises in the video. Only without it does the robot look itself.
                String found = central.isOffered()
                        ? PeopleRegistry.describeTags(live.lookOnce(camera.get()))
                        : registry.describe(faces.look());
                status.addEvent(found);
                completion.succeed(found);
            } catch (FaceException error) {
                completion.fail(error.getMessage());
            }
        });
    }

    /** Call once a second. */
    void check() {
        enrolments.tick(System.currentTimeMillis());
        recognition.tick(System.currentTimeMillis());
        if (--checksUntilCleanUp <= 0 && RobotHost.current() != null) {
            checksUntilCleanUp = CHECKS_BETWEEN_CLEAN_UPS;
            worker.execute(this::cleanUp);
        }
    }

    void close() {
        following.close();
        recognition.stop("The link is closing");
        enrolments.cancel();
        worker.shutdownNow();
    }

    private void cleanUp() {
        if (RobotHost.current() == null) {
            return;
        }
        try {
            registry.removeUnlisted(new BuddyFaces());
        } catch (FaceException error) {
            Log.w(TAG, "clean-up failed, it is tried again later: " + error.getMessage());
        }
    }

    private void runRecognition(String operator, AtomicBoolean isWanted) {
        CameraStreamer stream = camera.get();
        if (!isWanted.get() || stream == null) {
            return;
        }
        String ending = "The app left the screen";
        status.setRecognition(RecognitionFrame.starting(operator));
        try {
            live.run(stream, operator, isWanted::get);
        } catch (FaceException error) {
            ending = error.getMessage();
        } finally {
            status.setRecognition(null);
        }
        // Still wanted means it ended by itself. A later run has its own flag and is left alone.
        if (isWanted.get()) {
            recognition.stop(ending);
        }
    }

    private FaceDatabase availableFaces() {
        boolean isUsable = RobotHost.current() != null && !status.current().isParking && camera.get() != null;
        return isUsable ? new WithCamera(new BuddyFaces(central, status::setFacePreview), camera.get()) : null;
    }

    private final class RecognitionRuns implements RecognitionMode.Listener {
        private AtomicBoolean current = new AtomicBoolean();

        @Override
        public void onStarted(String operator) {
            AtomicBoolean isWanted = new AtomicBoolean(true);
            current = isWanted;
            Log.i(TAG, "recognition view on");
            sounds.play(Effect.ENGAGE);
            status.addEvent(Words.of(R.string.event_recognition_on));
            worker.execute(() -> runRecognition(operator, isWanted));
        }

        @Override
        public void onStopped(String reason) {
            current.set(false);
            following.follow.stop("The recognition view ended: " + reason);
            sounds.play(Effect.DISENGAGE);
            Log.i(TAG, "recognition view off: " + reason);
            status.addEvent(Words.of(R.string.event_recognition_off, reason));
        }
    }

    /** The face database, with the camera borrowed from the video stream while it is looked through. */
    private static final class WithCamera implements FaceDatabase {
        private final FaceDatabase faces;
        private final CameraStreamer stream;

        WithCamera(FaceDatabase faces, CameraStreamer stream) {
            this.faces = faces;
            this.stream = stream;
        }

        @Override
        public List<String> labels() throws FaceException {
            return faces.labels();
        }

        @Override
        public void forget(int index, String label) throws FaceException {
            faces.forget(index, label);
        }

        @Override
        public LearnedFace learn(String label, Guide guide) throws FaceException {
            return CameraLoan.use(stream, () -> faces.learn(label, guide));
        }

        @Override
        public List<Sighting> look() throws FaceException {
            return CameraLoan.use(stream, faces::look);
        }
    }
}
