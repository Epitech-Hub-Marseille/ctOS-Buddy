package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Drawable;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.R;
import com.ctos.buddy.link.ActionDefinitions;
import com.ctos.buddy.link.AutoPark;
import com.ctos.buddy.link.CameraZoom;
import com.ctos.buddy.link.CommandHandler;
import com.ctos.buddy.link.ControllerInfo;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.LedRequest;
import com.ctos.buddy.link.StatusLight;
import com.ctos.buddy.link.DeviceLinkClient;
import com.ctos.buddy.link.DriveSafety;
import com.ctos.buddy.link.Enrollment;
import com.ctos.buddy.link.Holds;
import com.ctos.buddy.link.LinkKeys;
import com.ctos.buddy.link.LinkListener;
import com.ctos.buddy.link.MotionWatchdog;
import com.ctos.buddy.link.PeopleAndPhoneCommands;
import com.ctos.buddy.link.RobotActions;
import com.ctos.buddy.link.RobotCommandHandler;
import com.ctos.buddy.link.follow.FollowHardware;
import com.ctos.buddy.link.nav.FloorHazards;
import com.ctos.buddy.link.nav.NavigationCommands;
import com.ctos.buddy.link.nav.MapPlan;
import com.ctos.buddy.link.nav.PoseEstimator;
import com.ctos.buddy.link.nav.RouteFollower;
import com.ctos.buddy.link.people.CentralFaces;
import com.ctos.buddy.link.people.EnrolmentProgress;
import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.people.Enrolments;
import com.ctos.buddy.link.people.FaceObservation;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.people.ProfileCard;
import com.ctos.buddy.link.phone.PhoneAccount;
import com.ctos.buddy.link.phone.PhoneStatus;
import com.ctos.buddy.link.sound.Effect;
import com.ctos.buddy.link.sound.SoundMode;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * One connection to one server: enrollment, the encrypted link, telemetry, the drive dead-man timer,
 * the camera stream, the telephone, face recognition and following. Closed and replaced when the robot is paired with a server or forgets it.
 */
final class LinkSession {
    private static final String TAG = "LinkSession";
    private static final long TELEMETRY_INTERVAL_MS = 1_000;
    /** Control and watching are dropped and taken again all the time while one operator works. */
    private static final long CONTROL_QUIET_MS = 2 * 60_000;
    private static final long WATCHED_QUIET_MS = 60_000;
    /** The result of an enrolment is reported again while it stays on the screen. */
    private static final long ENROLMENT_END_QUIET_MS = 5_000;
    private static final long PARKING_TICK_MS = 1_000;
    private static final long FEATURE_CHECK_MS = 1_000;
    /** The window is about 700 pixels wide, anything much larger is a mistake or an attack on memory. */
    private static final int MAX_PICTURE_SIDE = 2_048;
    private static final long ENROLLMENT_POLL_MS = 3_000;
    private static final long ENROLLMENT_RETRY_MS = 10_000;

    private final Context context;
    private final LinkStatusStore status = LinkStatusStore.get();
    private final DriveSafety wheelSafety = new DriveSafety();
    private final DriveSafety headSafety = new DriveSafety();
    private final CameraZoom zoom = new CameraZoom();
    private final NetworkReadings network;
    private final AutoPark autoPark;
    private final ScheduledExecutorService timers = Executors.newScheduledThreadPool(3);
    private final Thread setupThread = new Thread(this::setUp, "link-setup");
    private volatile DeviceLinkClient client;
    private volatile CameraStreamer camera;
    private volatile MicrophoneStreamer microphone;
    private final Speaker speaker = new Speaker();
    private final EmergencyAlarm alarm;
    private final RobotSounds sounds;
    private final PhoneFeature phone;
    private final CentralFaces central = new CentralFaces(this::sendFacePicture, SystemClock::elapsedRealtime);
    private final PeopleFeature people;
    private final PoseEstimator pose = new PoseEstimator();
    private final RouteFollower route = new RouteFollower(pose, RobotHost::current, new FloorHazards(LinkSession::surroundings));
    private MotionWatchdog watchdog;
    private final StatusLight light = new StatusLight();
    private volatile boolean isClosed;

    LinkSession(Context context) {
        alarm = new EmergencyAlarm(context, speaker, new EmergencyAlarm.Lights() {
            @Override
            public void set(boolean isRed) {
                RobotActions robot = RobotHost.current();
                if (robot != null) {
                    robot.setLeds(isRed ? LedRequest.steady("red") : LedRequest.off(), new LightAnswer());
                }
            }

            @Override
            public void release() {
                RobotActions robot = RobotHost.current();
                if (robot != null) {
                    robot.setLeds(LedRequest.off(), new LightAnswer());
                }
                // The status light is set again by the next telemetry tick.
                light.forget();
            }
        });
        this.context = context;
        sounds = RobotSounds.get(context);
        phone = new PhoneFeature(context, speaker, () -> microphone);
        network = new NetworkReadings(context);
        // A thread per answer: a docking run reports a handful of times, and BuddyOS must not be kept waiting.
        autoPark = new AutoPark(RobotHost::current, new ParkSettings(context), new ParkingEvents(),
                answer -> new Thread(answer, "docking-answer").start());
        people = new PeopleFeature(context, () -> camera, wheelSafety, central, new EnrolmentAnswers());
    }

    void start() {
        RobotHost.setBeforeDetach(this::stopMovingBeforeThePause);
        sounds.setSpeakerTaken(phone::isBusy);
        setupThread.start();
        // From the start, so that faces are forgotten even when there is no server to connect to.
        timers.scheduleWithFixedDelay(this::checkPeopleAndPhone, FEATURE_CHECK_MS, FEATURE_CHECK_MS, TimeUnit.MILLISECONDS);
    }

    void acceptEnrolment(String personId) {
        people.accept(personId);
    }

    void declineEnrolment(String personId) {
        people.decline(personId);
    }

    void dismissEnrolmentResult() {
        people.dismissResult();
    }

    void hangUp() {
        phone.hangUp();
    }

    void sendDigit(char digit) {
        phone.sendDigit(digit);
    }

    void dial(String number) {
        phone.dial(number);
    }

    /** A maintenance code typed on the keypad. The answer arrives in onMaintenanceChecked. */
    void verifyMaintenanceCode(String code) {
        DeviceLinkClient link = client;
        boolean isSent = link != null && link.verifyMaintenanceCode(code);
        MaintenanceResult.Kind kind = isSent ? MaintenanceResult.Kind.CHECKING : MaintenanceResult.Kind.OFFLINE;
        status.setMaintenance(new MaintenanceResult(kind, "", 0, System.currentTimeMillis()));
    }

    /** The wake-up button. The answer of the server arrives in onAiRequested. */
    void requestAi() {
        DeviceLinkClient link = client;
        boolean isSent = link != null && link.requestAi();
        if (!isSent) {
            status.setAiRequest(new AiRequestResult(AiRequestResult.Kind.OFFLINE, 0, System.currentTimeMillis()));
        }
    }

    void startRecognitionOnRobot() {
        String refusal = people.startRecognition(null);
        if (refusal != null) {
            Log.i(TAG, "recognition view refused: " + refusal);
        }
    }

    /** @return why following cannot start, or null when it started */
    String followOnRobot(String personId) {
        String refusal = people.startFollowingOnRobot(personId);
        if (refusal != null) {
            Log.i(TAG, "following refused: " + refusal);
        }
        return refusal;
    }

    void stopRecognitionOnRobot() {
        people.stopRecognition("Closed on the robot");
    }

    /** Once the activity paused the SDK is gone, and neither following nor the dead-man timer could stop the wheels. */
    /** Ends a route and stops the wheels. A route is driven on the robot's own, so it must end with whoever sent it. */
    private void stopRoute(String reason) {
        if (!route.isActive()) {
            return;
        }
        route.cancel(reason);
        RobotActions robot = RobotHost.current();
        if (robot != null) {
            robot.stopWheels();
        }
    }

    private void stopMovingBeforeThePause() {
        people.stopFollowing("The app left the screen");
        stopRoute("The app left the screen");
        wheelSafety.forceStopOnNextCheck();
        RobotActions robot = RobotHost.current();
        if (robot != null && wheelSafety.shouldStop(System.currentTimeMillis())) {
            robot.stopWheels();
        }
    }

    private boolean sendFacePicture(int ref, String personId, byte[] jpeg, boolean isFromVideo) {
        DeviceLinkClient link = client;
        return link != null && link.sendFacePicture(ref, personId, jpeg, isFromVideo);
    }

    private void checkPeopleAndPhone() {
        try {
            people.check();
            phone.check();
        } catch (RuntimeException error) {
            // As in checkParking: an exception would silently end the schedule.
            Log.e(TAG, "people and phone check failed", error);
        }
    }

    synchronized void close() {
        isClosed = true;
        setupThread.interrupt();
        autoPark.cancel(System.currentTimeMillis());
        phone.configure(null);
        people.close();
        if (camera != null) {
            camera.stop();
            microphone.stop();
        }
        speaker.close();
        if (client != null) {
            client.stop();
        }
        if (watchdog != null) {
            watchdog.stop();
        }
        timers.shutdownNow();
    }

    /** Applies a status change unless this session was replaced, late callbacks must not undo a reset. */
    private synchronized void report(Runnable change) {
        if (!isClosed) {
            change.run();
        }
    }

    private void setUp() {
        try {
            DeviceIdentity identity = DeviceIdentity.loadOrCreate(context);
            LinkConfig config = LinkConfig.load(context);
            if (config == null) {
                report(() -> {
                    status.setPairingAllowed(true);
                    status.setPhase(LinkStatus.Phase.SETUP_REQUIRED, context.getString(R.string.pairing_prompt));
                });
                return;
            }
            String fingerprint = LinkKeys.formatFingerprint(LinkKeys.fingerprint(identity.publicKey));
            String knownId = identity.deviceId(config.serverPublicKey);
            report(() -> {
                status.setCanChangeServer(config.isPairedOnScreen);
                status.setIdentity(config.serverUrl, config.deviceName, knownId != null ? knownId : "", fingerprint);
            });
            String deviceId = enroll(config, identity, fingerprint);
            if (deviceId != null) {
                connect(config, identity, deviceId);
            }
        } catch (IOException error) {
            report(() -> status.setPhase(LinkStatus.Phase.SETUP_REQUIRED, error.getMessage()));
        } catch (GeneralSecurityException error) {
            report(() -> status.setPhase(LinkStatus.Phase.SETUP_REQUIRED, "Key error: " + error.getMessage()));
        }
    }

    /** Registers the robot if needed and waits for the admin to approve it. Null when it ends unapproved. */
    private String enroll(LinkConfig config, DeviceIdentity identity, String fingerprint) throws GeneralSecurityException {
        Enrollment enrollment = new Enrollment(config.serverUrl);
        try {
            while (!isClosed) {
                try {
                    String deviceId = identity.deviceId(config.serverPublicKey);
                    if (deviceId == null) {
                        deviceId = enrollment.request(LinkKeys.encodePublicKey(identity.publicKey), ActionDefinitions.MODEL, config.deviceName);
                        identity.saveDeviceId(config.serverPublicKey, deviceId);
                        String newId = deviceId;
                        report(() -> status.setIdentity(config.serverUrl, config.deviceName, newId, fingerprint));
                    }
                    String result = enrollment.status(deviceId);
                    if (Enrollment.STATUS_ACTIVE.equals(result)) {
                        return deviceId;
                    }
                    if (!Enrollment.STATUS_PENDING.equals(result)) {
                        report(() -> status.setPhase(LinkStatus.Phase.REFUSED, "Enrollment ended with status \"" + result + "\""));
                        return null;
                    }
                    report(() -> status.setPhase(LinkStatus.Phase.AWAITING_APPROVAL, "Compare the fingerprint in the console and approve"));
                    Thread.sleep(ENROLLMENT_POLL_MS);
                } catch (IOException error) {
                    report(() -> status.setPhase(LinkStatus.Phase.OFFLINE, "Server unreachable: " + error.getMessage()));
                    Thread.sleep(ENROLLMENT_RETRY_MS);
                }
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private synchronized void connect(LinkConfig config, DeviceIdentity identity, String deviceId) throws GeneralSecurityException {
        if (isClosed) {
            return;
        }
        PublicKey serverKey = LinkKeys.decodePublicKey(config.serverPublicKey);
        client = new DeviceLinkClient(
                Enrollment.deviceSocketUrl(config.serverUrl), deviceId, identity.privateKey, serverKey,
                new NavigationCommands(
                        new PeopleAndPhoneCommands(
                                new RobotCommandHandler(wheelSafety, headSafety, zoom, autoPark, RobotHost::current),
                                autoPark, new Features()),
                        pose, route, autoPark, people::isFollowing, System::currentTimeMillis),
                new Events());
        camera = new CameraStreamer(context, client, zoom);
        microphone = new MicrophoneStreamer(client);
        client.start();
        timers.scheduleWithFixedDelay(this::sendTelemetry, TELEMETRY_INTERVAL_MS, TELEMETRY_INTERVAL_MS, TimeUnit.MILLISECONDS);
        watchdog = new MotionWatchdog(wheelSafety, headSafety, RobotHost::current, status::addEvent);
        watchdog.start();
        timers.scheduleWithFixedDelay(this::checkParking, PARKING_TICK_MS, PARKING_TICK_MS, TimeUnit.MILLISECONDS);
    }

    private void checkParking() {
        try {
            boolean isInUse = status.current().controller.active || camera.isRequested() || phone.isBusy()
                    || people.isEnrolling() || people.isRecognising();
            autoPark.tick(System.currentTimeMillis(), isInUse);
        } catch (RuntimeException error) {
            // An exception would silently end the schedule, and with it the parking time limit.
            Log.e(TAG, "parking check failed", error);
        }
    }

    /** What the floor sensors read, or null while the robot is not available. */
    private static com.ctos.buddy.link.follow.Surroundings surroundings() {
        RobotActions robot = RobotHost.current();
        return robot instanceof FollowHardware ? ((FollowHardware) robot).surroundings() : null;
    }

    private void sendTelemetry() {
        RobotActions robot = RobotHost.current();
        int battery = robot != null ? robot.batteryPercent() : -1;
        JsonObject metrics = new JsonObject();
        if (battery < 0) {
            // The SDK is not available while the app is paused, the tablet battery is the fallback.
            battery = tabletBatteryPercent();
            metrics.addProperty("batterySource", "tablet");
        }
        metrics.addProperty("camera", status.current().cameraActive ? "on" : "off");
        metrics.addProperty("microphone", status.current().microphoneActive ? "on" : "off");
        if (robot != null) {
            robot.addReadings(metrics);
        }
        metrics.addProperty("cameraZoom", zoom.level());
        metrics.addProperty("sounds", sounds.mode().word);
        autoPark.addReadings(metrics);
        // Charging only happens on the station, which is where the robot then is on the map.
        pose.onCharging(robot != null && robot.isCharging());
        pose.tick(System.currentTimeMillis());
        pose.addReadings(metrics);
        route.addReadings(metrics);
        addPhoneReadings(metrics);
        people.addReadings(metrics);
        network.addTo(metrics);
        int percent = Math.max(0, Math.min(100, battery));
        boolean isCharging = robot != null && robot.isCharging();
        report(() -> status.setBattery(percent, isCharging));
        showStatusLight(status.current().controller.isPersonInControl());
        status.setPose(pose.current());
        client.sendTelemetry(percent, metrics);
    }

    private void showStatusLight(boolean isControlled) {
        // The lights belong to the lockdown alarm while it lasts.
        if ("lockdown".equals(status.current().emergency)) {
            return;
        }
        RobotActions robot = RobotHost.current();
        if (robot == null) {
            light.forget();
            return;
        }
        StatusLight.Colour colour = light.change(isControlled, robot.isCharging());
        if (colour == null) {
            return;
        }
        if (colour == StatusLight.Colour.NEUTRAL) {
            robot.setMood("neutral", new LightAnswer());
        } else {
            robot.setLeds(LedRequest.steady(colour == StatusLight.Colour.RED ? "red" : "green"), new LightAnswer());
        }
    }

    private void addPhoneReadings(JsonObject metrics) {
        PhoneStatus current = phone.status();
        metrics.addProperty("phone", current.word());
        if (!current.detail.isEmpty()) {
            metrics.addProperty("phoneDetail", current.detail);
        }
    }

    private int tabletBatteryPercent() {
        BatteryManager manager = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        return manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    /** The server asks for these only while someone watches, the REC dot follows camera and microphone. */
    private synchronized void startCapture(int framesPerSecond) {
        if (!isClosed) {
            sounds.play(Effect.ENGAGE, "watched", WATCHED_QUIET_MS);
            camera.start(framesPerSecond);
            microphone.start();
        }
    }

    private synchronized void stopCapture() {
        camera.stop();
        microphone.stop();
        people.onVideoStopped();
        zoom.reset(); // the next watcher starts with the whole picture
    }

    /**
     * A JPEG or an animated GIF. Null when the data is not a picture of a sensible size.
     *
     * <p>Decoded from a file on purpose: given the bytes in memory, Android 9 reads the later frames
     * of a GIF on a thread that cannot reach Java memory and aborts the process, see decision 0007.
     * The file is deleted at once, the decoder keeps it open for as long as it needs it.
     */
    private Drawable decodePicture(byte[] data) {
        File file = null;
        try {
            file = File.createTempFile("screen-picture", null, context.getCacheDir());
            try (OutputStream out = new FileOutputStream(file)) {
                out.write(data);
            }
            return ImageDecoder.decodeDrawable(ImageDecoder.createSource(file), (decoder, info, source) -> {
                if (Math.max(info.getSize().getWidth(), info.getSize().getHeight()) > MAX_PICTURE_SIDE) {
                    throw new IllegalArgumentException("Picture is larger than " + MAX_PICTURE_SIDE + " pixels a side");
                }
            });
        } catch (IOException | IllegalArgumentException error) {
            Log.w(TAG, "the picture for the screen cannot be read: " + error.getMessage());
            return null;
        } finally {
            if (file != null && !file.delete()) {
                Log.w(TAG, "the temporary copy of the picture could not be deleted");
            }
        }
    }

    private boolean isSpeakerFree() {
        return !status.current().isParking && !phone.isBusy();
    }

    /** The ring tone and the caller are not the operator's to silence. */
    private void silenceOperator() {
        if (!phone.isBusy()) {
            speaker.stop();
        }
    }

    private final class Features implements PeopleAndPhoneCommands.Features {
        @Override
        public void hangUp() {
            phone.hangUp();
        }

        @Override
        public void identifyPeople(CommandHandler.Completion completion) {
            people.identify(completion);
        }

        @Override
        public void startRecognition(CommandHandler.Completion completion) {
            String refusal = people.startRecognition(status.current().controller.userName);
            if (refusal != null) {
                completion.fail(refusal);
            } else {
                completion.succeed();
            }
        }

        @Override
        public void stopRecognition(String reason) {
            people.stopRecognition(reason);
        }

        @Override
        public String startFollowing(String personId, String session) {
            String refusal = people.startFollowing(personId, session, status.current().controller.userName);
            if (refusal != null) {
                // In the system log too: the console is otherwise the only place that says why.
                Log.i(TAG, "following refused: " + refusal);
            }
            return refusal;
        }

        @Override
        public void keepFollowing(String session) {
            people.keepFollowing(session);
        }

        @Override
        public void stopFollowing(String reason) {
            people.stopFollowing(reason);
        }

        @Override
        public void setProfileStyle(boolean isProfiler) {
            new ProfileStyleSettings(context).setProfiler(isProfiler);
        }

        @Override
        public void setSounds(SoundMode mode) {
            sounds.setMode(mode);
        }

        @Override
        public void silence() {
            sounds.silence();
        }
    }

    private final class EnrolmentAnswers implements Enrolments.Listener {
        @Override
        public void onQuestion(EnrolmentRequest question) {
            if (question != null) {
                sounds.play(Effect.ALERT);
            }
            status.setEnrolment(question);
        }

        @Override
        public void onProgress(EnrolmentProgress progress) {
            if (progress != null && progress.isOver()) {
                Effect outcome = progress.state == EnrolmentProgress.State.DONE ? Effect.CONFIRM : Effect.DENY;
                sounds.play(outcome, "enrolment ended", ENROLMENT_END_QUIET_MS);
            }
            status.setEnrolmentProgress(progress);
        }

        @Override
        public void onSamples(String personId, List<byte[]> pictures) {
            for (byte[] picture : pictures) {
                central.offerSample(personId, picture);
            }
        }

        @Override
        public void onAnswer(String personId, String outcome, String photo, String message) {
            DeviceLinkClient link = client;
            if (link != null) {
                link.sendEnrolment(personId, outcome, photo, message);
            }
            // Also in the system log: the activity log on screen only exists while someone is in control.
            Log.i(TAG, "enrolment " + outcome + (message != null ? ": " + message : ""));
            status.addEvent("Enrolment " + outcome + (message != null ? ": " + message : ""));
        }
    }

    private final class ParkingEvents implements AutoPark.Listener {
        @Override
        public void onParkingStarted() {
            Log.i(TAG, "returning to base");
            sounds.play(Effect.ENGAGE);
            people.stopFollowing("Returning to base");
            people.stopRecognition("Returning to base");
            if (camera != null) {
                camera.hold(Holds.Reason.PARKING, true); // docking looks for the station with this camera
                microphone.hold(Holds.Reason.PARKING, true);
            }
            phone.hangUp();
            speaker.stop();
            report(() -> {
                status.setParking(true);
                status.addEvent(Words.of(R.string.event_returning));
            });
            timers.execute(LinkSession.this::sendTelemetry); // the console locks its controls on this
        }

        @Override
        public void onParkingEnded(String outcome) {
            Log.i(TAG, outcome);
            sounds.play(Effect.DISENGAGE);
            if (camera != null) {
                camera.hold(Holds.Reason.PARKING, false);
                microphone.hold(Holds.Reason.PARKING, false);
            }
            report(() -> {
                status.setParking(false);
                status.addEvent(outcome);
            });
            if (!isClosed) {
                timers.execute(LinkSession.this::sendTelemetry);
            }
        }
    }

    private final class Events implements LinkListener {
        @Override
        public void onStateChange(State state, String detail) {
            if (state == State.CLOSED) {
                people.cancelQuestion(); // the server could not be told the answer
                people.onVideoStopped(); // and the watchers are gone with the link
                stopRoute("The link to the server was lost"); // nobody is left to open doors or help at a lift
            }
            report(() -> {
                switch (state) {
                    case CONNECTING:
                        status.setPhase(LinkStatus.Phase.CONNECTING, "");
                        break;
                    case READY:
                        status.setPhase(LinkStatus.Phase.ONLINE, "");
                        break;
                    default:
                        status.setPhase(LinkStatus.Phase.OFFLINE, detail != null ? detail : "");
                }
            });
        }

        @Override
        public void onController(ControllerInfo controller) {
            if (controller.isPersonInControl()) {
                sounds.play(Effect.ENGAGE, "controlled", CONTROL_QUIET_MS);
            }
            report(() -> status.setController(controller));
            // At once, so that it cannot overtake a light the new controller orders next.
            showStatusLight(controller.isPersonInControl());
            people.onController(controller);
            if (!controller.active) {
                silenceOperator();
                wheelSafety.forceStopOnNextCheck();
                headSafety.forceStopOnNextCheck();
            }
        }

        @Override
        public void onScreenImage(byte[] jpeg) {
            if (jpeg == null) {
                report(status::removePicture);
                return;
            }
            Drawable picture = decodePicture(jpeg);
            if (picture == null) {
                report(() -> status.addEvent(Words.of(R.string.event_picture_unreadable)));
            } else {
                report(() -> status.showPicture(picture));
            }
        }

        @Override
        public void onSpeech(byte[] pcm) {
            if (isSpeakerFree() && speaker.say(pcm)) {
                report(() -> status.addEvent(Words.of(R.string.event_operator_speaking)));
            }
        }

        @Override
        public void onSoundClip(byte[] pcm) {
            if (isSpeakerFree()) {
                speaker.play(pcm);
                report(() -> status.addEvent(Words.of(R.string.event_playing_sound)));
            }
        }

        @Override
        public void onAnnouncement(byte[] pcm) {
            report(status::wake);
            alarm.announced(pcm.length * 1_000L / LinkConstants.AUDIO_BYTES_PER_SECOND);
            sounds.announce(pcm);
        }

        @Override
        public void onAudioStop() {
            silenceOperator();
        }

        @Override
        public void onPhoneAccount(PhoneAccount account) {
            report(() -> phone.configure(account));
        }

        @Override
        public void onMaintenanceChecked(boolean isOk, String name, int waitSeconds) {
            MaintenanceResult.Kind kind = isOk ? MaintenanceResult.Kind.OK
                    : waitSeconds > 0 ? MaintenanceResult.Kind.LOCKED : MaintenanceResult.Kind.WRONG;
            report(() -> {
                status.setMaintenance(new MaintenanceResult(kind, name, waitSeconds, System.currentTimeMillis()));
                if (isOk) {
                    status.addEvent(Words.of(R.string.event_prefs_opened, name));
                }
            });
        }

        @Override
        public void onEmergency(String kind) {
            alarm.follow(kind);
            if (!"none".equals(kind)) {
                // Whatever the robot was doing with its wheels and head ends now.
                wheelSafety.forceStopOnNextCheck();
                headSafety.forceStopOnNextCheck();
                status.addEvent(Words.of(R.string.event_emergency, kind));
            }
            report(() -> status.setEmergency(kind));
        }

        @Override
        public void onEmergencyNotice(String kind) {
            alarm.notice(kind);
            status.addEvent(Words.of(R.string.event_code_about, kind));
            report(() -> status.setNotice(kind));
        }

        @Override
        public void onMapPlan(MapPlan plan) {
            report(() -> status.setPlan(plan));
        }

        @Override
        public void onAiRequested(String answer, int listeners, int waitSeconds) {
            AiRequestResult.Kind kind = "sent".equals(answer) ? AiRequestResult.Kind.SENT
                    : "wait".equals(answer) ? AiRequestResult.Kind.WAIT : AiRequestResult.Kind.NO_AI;
            int number = kind == AiRequestResult.Kind.WAIT ? waitSeconds : listeners;
            report(() -> {
                status.setAiRequest(new AiRequestResult(kind, number, System.currentTimeMillis()));
                if (kind == AiRequestResult.Kind.SENT) {
                    status.addEvent(Words.of(R.string.event_ai_asked));
                }
            });
        }

        @Override
        public void onEnrolmentRequest(EnrolmentRequest request) {
            report(() -> people.ask(request));
        }

        @Override
        public void onServerRecognition(boolean isOffered) {
            central.setOffered(isOffered);
        }

        @Override
        public void onFacesSeen(int ref, boolean isFailed, List<FaceObservation> faces) {
            central.answer(ref, isFailed, faces);
        }

        @Override
        public void onPeople(List<Person> listed) {
            report(() -> people.replace(listed));
        }

        @Override
        public void onPersonCard(String personId, ProfileCard card) {
            report(() -> people.addCard(personId, card));
        }

        @Override
        public void onRevoked() {
            report(people::forgetEveryone);
        }

        @Override
        public void onVideoStart(int framesPerSecond) {
            startCapture(framesPerSecond);
        }

        @Override
        public void onVideoStop() {
            stopCapture();
        }

        @Override
        public void onCommandReceived(String action, boolean isLiveControl) {
            report(() -> status.commandReceived(action, isLiveControl));
        }

        @Override
        public void onCommandSucceeded(String action) {
            report(() -> status.commandSucceeded(action));
        }

        @Override
        public void onCommandError(String action, String message) {
            report(() -> status.commandFailed(action, message));
        }
    }

    /** A light that cannot be set is only worth a line in the log. */
    private static final class LightAnswer implements CommandHandler.Completion {
        @Override
        public void succeed() {
        }

        @Override
        public void fail(String message) {
            Log.w(TAG, "status light: " + message);
        }
    }
}
