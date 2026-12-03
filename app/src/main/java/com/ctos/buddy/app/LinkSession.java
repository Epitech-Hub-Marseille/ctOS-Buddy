package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.BatteryManager;
import android.util.Log;
import com.ctos.buddy.R;
import com.ctos.buddy.link.ActionDefinitions;
import com.ctos.buddy.link.AutoPark;
import com.ctos.buddy.link.CameraZoom;
import com.ctos.buddy.link.ControllerInfo;
import com.ctos.buddy.link.DeviceLinkClient;
import com.ctos.buddy.link.DriveSafety;
import com.ctos.buddy.link.Enrollment;
import com.ctos.buddy.link.LinkKeys;
import com.ctos.buddy.link.LinkListener;
import com.ctos.buddy.link.MotionWatchdog;
import com.ctos.buddy.link.RobotActions;
import com.ctos.buddy.link.RobotCommandHandler;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * One connection to one server: enrollment, the encrypted link, telemetry, the drive dead-man timer
 * and the camera stream. Closed and replaced when the robot is paired with a server or forgets it.
 */
final class LinkSession {
    private static final String TAG = "LinkSession";
    private static final long TELEMETRY_INTERVAL_MS = 1_000;
    private static final long PARKING_TICK_MS = 1_000;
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
    private final ScheduledExecutorService timers = Executors.newScheduledThreadPool(2);
    private final Thread setupThread = new Thread(this::setUp, "link-setup");
    private DeviceLinkClient client;
    private CameraStreamer camera;
    private MicrophoneStreamer microphone;
    private final Speaker speaker = new Speaker();
    private MotionWatchdog watchdog;
    private volatile boolean isClosed;

    LinkSession(Context context) {
        this.context = context;
        network = new NetworkReadings(context);
        // A thread per answer: a docking run reports a handful of times, and BuddyOS must not be kept waiting.
        autoPark = new AutoPark(RobotHost::current, new ParkSettings(context), new ParkingEvents(),
                answer -> new Thread(answer, "docking-answer").start());
    }

    void start() {
        setupThread.start();
    }

    synchronized void close() {
        isClosed = true;
        setupThread.interrupt();
        autoPark.cancel(System.currentTimeMillis());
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
                new RobotCommandHandler(wheelSafety, headSafety, zoom, autoPark, RobotHost::current), new Events());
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
            boolean isInUse = status.current().controller.active || camera.isRequested();
            autoPark.tick(System.currentTimeMillis(), isInUse);
        } catch (RuntimeException error) {
            // An exception would silently end the schedule, and with it the parking time limit.
            Log.e(TAG, "parking check failed", error);
        }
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
        autoPark.addReadings(metrics);
        network.addTo(metrics);
        int percent = Math.max(0, Math.min(100, battery));
        boolean isCharging = robot != null && robot.isCharging();
        report(() -> status.setBattery(percent, isCharging));
        client.sendTelemetry(percent, metrics);
    }

    private int tabletBatteryPercent() {
        BatteryManager manager = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        return manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    /** The server asks for these only while someone watches, the REC dot follows camera and microphone. */
    private synchronized void startCapture(int framesPerSecond) {
        if (!isClosed) {
            camera.start(framesPerSecond);
            microphone.start();
        }
    }

    private synchronized void stopCapture() {
        camera.stop();
        microphone.stop();
        zoom.reset(); // the next watcher starts with the whole picture
    }

    /** Null when the data is not a picture of a sensible size. */
    private static Bitmap decodePicture(byte[] jpeg) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outWidth > MAX_PICTURE_SIDE || bounds.outHeight > MAX_PICTURE_SIDE) {
            return null;
        }
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
    }

    private final class ParkingEvents implements AutoPark.Listener {
        @Override
        public void onParkingStarted() {
            Log.i(TAG, "returning to base");
            if (camera != null) {
                camera.setSuspended(true); // docking looks for the station with this camera
                microphone.setSuspended(true);
            }
            speaker.stop();
            report(() -> {
                status.setParking(true);
                status.addEvent("Returning to base, camera paused");
            });
            timers.execute(LinkSession.this::sendTelemetry); // the console locks its controls on this
        }

        @Override
        public void onParkingEnded(String outcome) {
            Log.i(TAG, outcome);
            if (camera != null) {
                camera.setSuspended(false);
                microphone.setSuspended(false);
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
            report(() -> status.setController(controller));
            if (!controller.active) {
                speaker.stop();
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
            Bitmap picture = decodePicture(jpeg);
            if (picture == null) {
                report(() -> status.addEvent("The picture could not be read"));
            } else {
                report(() -> status.showPicture(picture));
            }
        }

        @Override
        public void onSpeech(byte[] pcm) {
            if (!status.current().isParking && speaker.say(pcm)) {
                report(() -> status.addEvent("The operator is speaking"));
            }
        }

        @Override
        public void onSoundClip(byte[] pcm) {
            if (!status.current().isParking) {
                speaker.play(pcm);
                report(() -> status.addEvent("Playing a sound"));
            }
        }

        @Override
        public void onAudioStop() {
            speaker.stop();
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
}
