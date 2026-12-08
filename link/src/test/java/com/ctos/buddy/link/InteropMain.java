package com.ctos.buddy.link;

import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.people.Enrolments;
import com.ctos.buddy.link.people.FaceObservation;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.phone.PhoneAccount;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A simulated Buddy for the JVM. It uses the real client, command handler and motion watchdog with a fake robot and synthetic video, and checks the whole scenario that
 * tools/interop-server.mjs plays. Started by scripts/interop.sh.
 * Arguments: url, fixture json, file holding the server public key.
 */
public final class InteropMain {
    private static final long WAIT_MS = 10_000;
    /** Size of the picture tools/interop-server.mjs sends, larger than one part. */
    private static final int SCREEN_BYTES = 60_000;
    /** Sizes of the speech and clip tools/interop-server.mjs sends. */
    private static final int SPEECH_BYTES = 3_200;
    private static final int CLIP_BYTES = 64_000;
    private static final int SYNTHETIC_KEY_BYTES = 90_000;
    private static final int SYNTHETIC_DELTA_BYTES = 5_000;

    private static final int LOOK_REF = 1;
    /** Larger than one part, tools/interop-server.mjs expects the same. */
    private static final int FACE_BYTES = 90_000;

    public static void main(String[] args) throws Exception {
        JsonObject fixture = JsonParser.parseString(new String(Files.readAllBytes(Paths.get(args[1])))).getAsJsonObject();
        PrivateKey identity = KeyFactory.getInstance("EC").generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(fixture.get("devicePrivateKey").getAsString())));
        PublicKey serverKey = LinkKeys.decodePublicKey(new String(Files.readAllBytes(Paths.get(args[2]))));

        FakeRobot robot = new FakeRobot();
        DriveSafety safety = new DriveSafety();
        DriveSafety headSafety = new DriveSafety();
        AtomicBoolean ready = new AtomicBoolean(false);
        AtomicBoolean controllerSeen = new AtomicBoolean(false);
        AtomicBoolean cameraRunning = new AtomicBoolean(false);
        DeviceLinkClient[] holder = new DeviceLinkClient[1];

        LinkListener listener = new LinkListener() {
            @Override
            public void onScreenImage(byte[] jpeg) {
                if (jpeg != null) {
                    robot.calls.add("screen:" + jpeg.length);
                }
            }

            @Override
            public void onSpeech(byte[] pcm) {
                robot.calls.add("speech:" + pcm.length);
            }

            @Override
            public void onAnnouncement(byte[] pcm) {
                robot.calls.add("announcement:" + pcm.length);
            }

            @Override
            public void onSoundClip(byte[] pcm) {
                robot.calls.add("clip:" + pcm.length);
            }

            @Override
            public void onAudioStop() {
            }

            @Override
            public void onStateChange(State state, String detail) {
                System.out.println("state " + state + (detail != null ? " " + detail : ""));
                if (state == State.READY) {
                    ready.set(true);
                }
            }

            @Override
            public void onController(ControllerInfo controller) {
                if (controller.active && "Test Operator".equals(controller.userName)) {
                    controllerSeen.set(true);
                }
            }

            @Override
            public void onCommandReceived(String action, boolean isLiveControl) {
            }

            @Override
            public void onCommandSucceeded(String action) {
            }

            @Override
            public void onCommandError(String action, String message) {
                System.out.println("command error " + action + ": " + message);
            }

            @Override
            public void onPhoneAccount(PhoneAccount account) {
                if (account != null) {
                    robot.calls.add("phone:" + account.username + "@" + account.server + ":" + account.port);
                }
            }

            @Override
            public void onEnrolmentRequest(EnrolmentRequest request) {
                robot.calls.add("enrol:" + request.name);
                holder[0].sendEnrolment(request.personId, Enrolments.DECLINED, null, null);
            }

            @Override
            public void onServerRecognition(boolean isOffered) {
                if (isOffered) {
                    // Sent from the callback only to keep the harness short, the app looks from its own thread.
                    holder[0].sendFacePicture(LOOK_REF, null, new byte[FACE_BYTES], false);
                }
            }

            @Override
            public void onFacesSeen(int ref, boolean isFailed, List<FaceObservation> faces) {
                if (ref == LOOK_REF && !isFailed && faces.size() == 1) {
                    robot.calls.add("faces:" + faces.get(0).sighting.label);
                }
            }

            @Override
            public void onPersonCard(String personId, com.ctos.buddy.link.people.ProfileCard card) {
            }

            @Override
            public void onPeople(List<Person> people) {
                robot.calls.add("people:" + people.size());
            }

            @Override
            public void onRevoked() {
            }

            @Override
            public void onVideoStart(int framesPerSecond) {
                cameraRunning.set(true);
            }

            @Override
            public void onVideoStop() {
                cameraRunning.set(false);
            }
        };
        holder[0] = new DeviceLinkClient(args[0], fixture.get("deviceId").getAsString(), identity, serverKey,
                new RobotCommandHandler(safety, headSafety, new CameraZoom(), Handlers.park(robot, new AutoParkTest.FakeSettings()), () -> robot), listener);
        MotionWatchdog watchdog = new MotionWatchdog(safety, headSafety, () -> robot, line -> System.out.println(line));
        watchdog.start();
        holder[0].start();
        VideoSender video = new VideoSender(holder[0]);

        waitFor(ready, "link ready");
        waitFor(controllerSeen, "controller announcement");
        long frame = 0;
        long deadline = System.currentTimeMillis() + 3_000;
        JsonObject metrics = new JsonObject();
        metrics.addProperty("camera", "on");
        holder[0].sendTelemetry(robot.batteryPercent(), metrics);
        while (System.currentTimeMillis() < deadline) {
            if (cameraRunning.get()) {
                boolean isKey = frame % 3 == 0;
                video.send(syntheticPicture(isKey), isKey);
                holder[0].sendAudio(new byte[LinkConstants.AUDIO_PIECE_BYTES]);
                // A microphone that does not record reads nothing. The server drops a link that sends it.
                holder[0].sendAudio(new byte[0]);
                frame++;
            }
            Thread.sleep(200);
        }
        holder[0].stop();
        watchdog.stop();

        System.out.println("robot calls: " + robot.calls);
        boolean ok = robot.saw("speak:hi") && robot.saw("mood:happy") && robot.saw("move:1.0,90.0")
                && robot.saw("drive:0.1,0.0") && robot.saw("stop") && robot.saw("screen:" + SCREEN_BYTES)
                && robot.saw("speech:" + SPEECH_BYTES) && robot.saw("clip:" + CLIP_BYTES) && robot.saw("announcement:" + SPEECH_BYTES)
                && robot.saw("phone:6001@pbx.example.org:5060") && robot.saw("enrol:Ada") && robot.saw("people:1") && robot.saw("faces:ppl-000000000001") && frame > 0 && !cameraRunning.get();
        System.out.println(ok ? "simulator ok" : "simulator FAILED");
        System.exit(ok ? 0 : 1);
    }

    private static void waitFor(AtomicBoolean flag, String what) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MS;
        while (!flag.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        if (!flag.get()) {
            System.out.println("timeout waiting for " + what);
            System.exit(1);
        }
    }

    /** Not decodable video: a start code and filler, with key pictures large enough to be split. */
    private static byte[] syntheticPicture(boolean isKey) {
        byte[] picture = new byte[isKey ? SYNTHETIC_KEY_BYTES : SYNTHETIC_DELTA_BYTES];
        picture[3] = 1;
        picture[4] = (byte) (isKey ? 0x67 : 0x41);
        return picture;
    }
}
