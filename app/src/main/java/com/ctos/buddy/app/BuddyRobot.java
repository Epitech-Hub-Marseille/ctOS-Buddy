package com.ctos.buddy.app;

import android.bluetooth.BluetoothAdapter;
import android.os.RemoteException;
import android.util.Log;
import com.bfr.buddy.companion.shared.TaskParameters;
import com.bfr.buddy.speech.shared.ITTSCallback;
import com.bfr.buddy.ui.shared.FacialExpression;
import com.bfr.buddy.ui.shared.LabialExpression;
import com.bfr.buddy.usb.shared.IUsbCommadRsp;
import com.bfr.buddy.vision.shared.IVisionRsp;
import com.bfr.buddysdk.BuddySDK;
import com.bfr.buddysdk.sensors.CliffSensor;
import com.bfr.buddysdk.sensors.CliffSensors;
import com.bfr.buddysdk.sensors.TofSensor;
import com.bfr.buddysdk.sensors.TouchSensor;
import com.bfr.buddysdk.sensors.USSensor;
import com.bfr.buddysdk.services.companion.Task;
import com.bfr.buddysdk.services.companion.TaskCallback;
import com.ctos.buddy.link.CommandHandler;
import com.ctos.buddy.link.Docking;
import com.ctos.buddy.link.LedRequest;
import com.ctos.buddy.link.RobotActions;
import com.ctos.buddy.link.follow.FloorReading;
import com.ctos.buddy.link.follow.FollowHardware;
import com.ctos.buddy.link.follow.Surroundings;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The only class that calls the Buddy SDK (user guide 2.4, chapter 8). Only use it after
 * onSDKReady. Compiles against SDK 2.4.4.
 */
final class BuddyRobot implements RobotActions, CameraSource, FollowHardware {
    private static final String TAG = "BuddyRobot";
    private static final double MOOD_SPEED = 0.5;
    private static final float TURN_SPEED_DEGREES_PER_SECOND = 60f;
    private static final float MOVE_SPEED_METERS_PER_SECOND = 0.3f;
    private static final float MAX_ACCELERATION = 0.5f;
    private static final String WHEEL_MOVE_FINISHED = "WHEEL_MOVE_FINISHED";
    private static final String ACK_OK = "OK";
    private static final String YAW_FINISHED = "NO_MOVE_FINISHED";
    private static final String PITCH_FINISHED = "YES_MOVE_FINISHED";
    /** The SDK answers "Canceled" on the success path when another movement takes over. */
    private static final String CANCELED_MARKER = "ancel";
    private static final float HEAD_YAW_DEGREES_PER_SECOND = 50f;
    private static final float HEAD_PITCH_DEGREES_PER_SECOND = 30f;
    private static final int RIGHT_SHOULDER_LED = 0;
    private static final int LEFT_SHOULDER_LED = 1;
    private static final int HEART_LED = 2;
    private static final int ENABLE = 1;
    private static final int WIDE_ANGLE_CAMERA = 0;
    /** Name of the docking task in the Companion service (BuddyOS 1.5.0). The guide does not list it. */
    private static final String DOCKING_TASK = "startDocking";
    private static final String RESOURCE = "com.bfr.buddy.resource.";
    private static final String[] DOCKING_RESOURCES = {RESOURCE + "HEAD", RESOURCE + "WHEELS",
            RESOURCE + "SENSOR_MODULE", RESOURCE + "SPEECH", RESOURCE + "VISION", RESOURCE + "FACE", RESOURCE + "LEDS"};
    private static final long CAMERA_RELEASE_TIMEOUT_MS = 3_000;

    private volatile boolean wheelsEnabled = false;
    private volatile boolean headEnabled = false;
    private double liveYawSpeed = 0;
    private double livePitchSpeed = 0;
    private boolean hasLoggedReadings = false;

    BuddyRobot() {
        // Downloads the TTS licence on first use, needed before speaking.
        BuddySDK.Speech.loadReadSpeaker();
        // Without this the distance sensors only report "disabled". It does not move anything.
        BuddySDK.USB.enableSensorModule(true, new LoggingRsp("enableSensorModule"));
    }

    @Override
    public void speak(String text, final CommandHandler.Completion completion) {
        BuddySDK.Speech.startSpeaking(text, LabialExpression.SPEAK_NEUTRAL, new ITTSCallback.Stub() {
            @Override
            public void onSuccess(String message) {
                completion.succeed();
            }

            @Override
            public void onPause() {
            }

            @Override
            public void onResume() {
            }

            @Override
            public void onError(String error) {
                completion.fail("Speech failed: " + error);
            }
        });
    }

    @Override
    public void setMood(String mood, CommandHandler.Completion completion) {
        FacialExpression expression = expressionFor(mood);
        if (expression == null) {
            completion.fail("Unknown mood: " + mood);
            return;
        }
        // setMood also sets the LEDs, so the shoulders match the face (guide, section Face).
        BuddySDK.UI.setMood(expression, MOOD_SPEED, null);
        completion.succeed();
    }

    /** Console mood names to SDK expressions. "sleepy" has no exact match, TIRED is the closest. */
    private static FacialExpression expressionFor(String mood) {
        if (mood.equals("sleepy")) {
            return FacialExpression.TIRED;
        }
        try {
            return FacialExpression.valueOf(mood.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    @Override
    public void moveBy(final double forwardMeters, final double turnDegrees, final CommandHandler.Completion completion) {
        ensureWheels(new Runnable() {
            @Override
            public void run() {
                rotateThenMove(forwardMeters, turnDegrees, completion);
            }
        }, completion);
    }

    private void rotateThenMove(final double forwardMeters, double turnDegrees, final CommandHandler.Completion completion) {
        Runnable move = new Runnable() {
            @Override
            public void run() {
                moveStraight(forwardMeters, completion);
            }
        };
        if (turnDegrees == 0) {
            move.run();
            return;
        }
        float speed = (float) Math.copySign(TURN_SPEED_DEGREES_PER_SECOND, turnDegrees);
        BuddySDK.USB.rotateBuddy(speed, (float) Math.abs(turnDegrees), new FinishedRsp(WHEEL_MOVE_FINISHED, move, completion));
    }

    private void moveStraight(double forwardMeters, CommandHandler.Completion completion) {
        if (forwardMeters == 0) {
            completion.succeed();
            return;
        }
        float speed = (float) Math.copySign(MOVE_SPEED_METERS_PER_SECOND, forwardMeters);
        BuddySDK.USB.moveBuddy(speed, (float) Math.abs(forwardMeters), new FinishedRsp(WHEEL_MOVE_FINISHED, new Runnable() {
            @Override
            public void run() {
                completion.succeed();
            }
        }, completion));
    }

    @Override
    public void drive(final double linear, final double angular) {
        if (!wheelsEnabled) {
            // The first command only enables the motors, the stream carries on 100 ms later.
            ensureWheels(new Runnable() {
                @Override
                public void run() {
                }
            }, null);
            return;
        }
        // SDK 2.4.4 takes an IUsbCommadRsp here, not the TaskCallback printed in the user guide.
        // Units follow the guide: m/s and rad/s, like the drive action of the contract.
        BuddySDK.USB.setBuddySpeed((float) linear, (float) angular, MAX_ACCELERATION, new IUsbCommadRsp.Stub() {
            @Override
            public void onSuccess(String message) {
            }

            @Override
            public void onFailed(String error) {
                Log.w(TAG, "drive failed: " + error);
            }
        });
    }

    @Override
    public void stopWheels() {
        // The emergency stop can leave motors disabled, so the next movement enables them again.
        wheelsEnabled = false;
        BuddySDK.USB.emergencyStopMotors(new LoggingRsp("emergencyStopMotors"));
    }

    @Override
    public void moveHead(final Double yawDegrees, final Double pitchDegrees, final CommandHandler.Completion completion) {
        ensureHead(new Runnable() {
            @Override
            public void run() {
                turnThenTilt(yawDegrees, pitchDegrees, completion);
            }
        }, completion);
    }

    private void turnThenTilt(Double yawDegrees, final Double pitchDegrees, final CommandHandler.Completion completion) {
        Runnable tilt = new Runnable() {
            @Override
            public void run() {
                tiltHead(pitchDegrees, completion);
            }
        };
        if (yawDegrees == null) {
            tilt.run();
            return;
        }
        BuddySDK.USB.buddySayNo(HEAD_YAW_DEGREES_PER_SECOND, yawDegrees.floatValue(),
                new FinishedRsp(YAW_FINISHED, tilt, completion));
    }

    private void tiltHead(Double pitchDegrees, final CommandHandler.Completion completion) {
        Runnable done = new Runnable() {
            @Override
            public void run() {
                completion.succeed();
            }
        };
        if (pitchDegrees == null) {
            done.run();
            return;
        }
        BuddySDK.USB.buddySayYes(HEAD_PITCH_DEGREES_PER_SECOND, pitchDegrees.floatValue(),
                new FinishedRsp(PITCH_FINISHED, done, completion));
    }

    @Override
    public synchronized void driveHead(double yawSpeed, double pitchSpeed) {
        if (!headEnabled) {
            // The first command only enables the motors, the stream carries on 100 ms later.
            ensureHead(new Runnable() {
                @Override
                public void run() {
                }
            }, null);
            return;
        }
        // A repeated call would cancel the running movement, so the SDK only hears about changes.
        if (yawSpeed != liveYawSpeed) {
            liveYawSpeed = yawSpeed;
            if (yawSpeed == 0) {
                BuddySDK.USB.buddyStopNoMove(new LoggingRsp("stop yaw"));
            } else {
                BuddySDK.USB.buddySayNoStraight((float) yawSpeed, new LoggingRsp("yaw"));
            }
        }
        if (pitchSpeed != livePitchSpeed) {
            livePitchSpeed = pitchSpeed;
            if (pitchSpeed == 0) {
                BuddySDK.USB.buddyStopYesMove(new LoggingRsp("stop pitch"));
            } else {
                BuddySDK.USB.buddySayYesStraight((float) pitchSpeed, new LoggingRsp("pitch"));
            }
        }
    }

    @Override
    public synchronized void stopHead() {
        liveYawSpeed = 0;
        livePitchSpeed = 0;
        headEnabled = false;
        BuddySDK.USB.buddyStopNoMove(new LoggingRsp("stop yaw"));
        BuddySDK.USB.buddyStopYesMove(new LoggingRsp("stop pitch"));
    }

    @Override
    public void setLeds(LedRequest request, CommandHandler.Completion completion) {
        IUsbCommadRsp answer = new AnswerRsp("Lights", completion);
        boolean isAll = request.target.equals(LedRequest.ALL);
        if (request.effect.equals(LedRequest.FADE)) {
            BuddySDK.USB.fadeAllLed(request.hexColor, request.periodMs, answer);
        } else if (request.effect.equals(LedRequest.BLINK)) {
            if (isAll) {
                BuddySDK.USB.blinkAllLed(request.hexColor, request.periodMs, answer);
            } else {
                BuddySDK.USB.blinkLed(ledId(request.target), request.hexColor, request.periodMs, answer);
            }
        } else if (isAll) {
            BuddySDK.USB.updateAllLed(request.hexColor, answer);
        } else {
            BuddySDK.USB.updateLedColor(ledId(request.target), request.hexColor, answer);
        }
    }

    private static int ledId(String target) {
        switch (target) {
            case LedRequest.LEFT_SHOULDER:
                return LEFT_SHOULDER_LED;
            case LedRequest.RIGHT_SHOULDER:
                return RIGHT_SHOULDER_LED;
            default:
                return HEART_LED;
        }
    }

    @Override
    public void ledsOff(CommandHandler.Completion completion) {
        BuddySDK.USB.stopAllLed(new AnswerRsp("Lights off", completion));
    }

    @Override
    public void setVolume(int percent, CommandHandler.Completion completion) {
        BuddySDK.Speech.setSpeakerVolume(percent);
        completion.succeed();
    }

    @Override
    public void stopSpeaking() {
        BuddySDK.Speech.stopSpeaking();
    }

    @Override
    public void addReadings(JsonObject metrics) {
        try {
            metrics.addProperty("volumePercent", BuddySDK.Speech.getSpeakerVolume());
            metrics.addProperty("headYawDeg", BuddySDK.Actuators.getNoPosition());
            metrics.addProperty("headPitchDeg", BuddySDK.Actuators.getYesPosition());
            metrics.addProperty("charging", BuddySDK.Sensors.Battery().isCharging() ? "yes" : "no");
            metrics.addProperty("distanceFrontMm", BuddySDK.Sensors.TofSensors().FrontMiddle().getDistance());
            // The side sensors cross over (guide, proximity sensors): FrontRight() looks to the robot's left.
            metrics.addProperty("distanceFrontLeftMm", BuddySDK.Sensors.TofSensors().FrontRight().getDistance());
            metrics.addProperty("distanceFrontRightMm", BuddySDK.Sensors.TofSensors().FrontLeft().getDistance());
            metrics.addProperty("distanceBackMm", BuddySDK.Sensors.TofSensors().Back().getDistance());
            metrics.addProperty("ultrasonicLeftMm", BuddySDK.Sensors.USSensors().LeftUS().getDistance());
            metrics.addProperty("ultrasonicRightMm", BuddySDK.Sensors.USSensors().RightUS().getDistance());
            metrics.addProperty("ambientSoundDb", Math.round(BuddySDK.Sensors.Microphone().getAmbiantSound()));
            metrics.addProperty("touched", touchedZones());
            metrics.addProperty("floorSensors", describeFloor(floorReadings()));
            metrics.addProperty("frontSensors", frontDistances() != null ? "ok" : "error");
            logFirstReadings(metrics);
        } catch (RuntimeException error) {
            // Sensor objects are empty until the motor board sent its first values.
            Log.d(TAG, "readings not available yet: " + error);
        }
    }

    @Override
    public void lookAhead(double pitchDegrees) {
        moveHead(0.0, pitchDegrees, new LoggingCompletion("look ahead"));
    }

    @Override
    public Surroundings surroundings() {
        try {
            return new Surroundings(frontDistances(), floorReadings(),
                    BuddySDK.Sensors.HeadTouchSensors().Top().isTouched());
        } catch (RuntimeException error) {
            Log.w(TAG, "the sensors cannot be read: " + error);
            return null;
        }
    }

    /** The three time-of-flight and two ultrasound sensors at the front, null when one reports an error. */
    private static int[] frontDistances() {
        TofSensor[] light = {BuddySDK.Sensors.TofSensors().FrontMiddle(), BuddySDK.Sensors.TofSensors().FrontLeft(),
                BuddySDK.Sensors.TofSensors().FrontRight()};
        USSensor[] sound = {BuddySDK.Sensors.USSensors().LeftUS(), BuddySDK.Sensors.USSensors().RightUS()};
        int[] distances = new int[light.length + sound.length];
        for (int index = 0; index < light.length; index++) {
            if (light[index].getError()) {
                return null;
            }
            distances[index] = light[index].getDistance();
        }
        for (int index = 0; index < sound.length; index++) {
            if (sound[index].getError()) {
                return null;
            }
            distances[light.length + index] = sound[index].getDistance();
        }
        return distances;
    }

    private static FloorReading[] floorReadings() {
        CliffSensors sensors = BuddySDK.Sensors.CliffSensors();
        CliffSensor[] all = {sensors.Cliff1(), sensors.Cliff2(), sensors.Cliff3(), sensors.Cliff4(),
                sensors.Cliff5(), sensors.Cliff6(), sensors.Cliff7()};
        FloorReading[] readings = new FloorReading[all.length];
        for (int index = 0; index < all.length; index++) {
            readings[index] = new FloorReading(all[index].getDistance(), all[index].getAlarm(), all[index].getError());
        }
        return readings;
    }

    private static String describeFloor(FloorReading[] readings) {
        List<String> described = new ArrayList<>();
        for (FloorReading reading : readings) {
            described.add(reading.describe());
        }
        return String.join(" ", described);
    }

    /** One line per app start, to check the sensors over adb without a console. */
    private void logFirstReadings(JsonObject metrics) {
        if (!hasLoggedReadings) {
            hasLoggedReadings = true;
            Log.i(TAG, "first sensor readings: " + metrics);
        }
    }

    private static String touchedZones() {
        List<String> touched = new ArrayList<>();
        addIfTouched(touched, "head top", BuddySDK.Sensors.HeadTouchSensors().Top());
        addIfTouched(touched, "head left", BuddySDK.Sensors.HeadTouchSensors().Left());
        addIfTouched(touched, "head right", BuddySDK.Sensors.HeadTouchSensors().Right());
        addIfTouched(touched, "torso", BuddySDK.Sensors.BodyTouchSensors().Torso());
        addIfTouched(touched, "left shoulder", BuddySDK.Sensors.BodyTouchSensors().LeftShoulder());
        addIfTouched(touched, "right shoulder", BuddySDK.Sensors.BodyTouchSensors().RightShoulder());
        return touched.isEmpty() ? "nothing" : String.join(", ", touched);
    }

    private static void addIfTouched(List<String> touched, String zone, TouchSensor sensor) {
        if (sensor.isTouched()) {
            touched.add(zone);
        }
    }

    private void ensureHead(final Runnable next, final CommandHandler.Completion completion) {
        if (headEnabled) {
            next.run();
            return;
        }
        final Runnable enablePitch = new Runnable() {
            @Override
            public void run() {
                BuddySDK.USB.enableYesMove(ENABLE, new EnabledRsp("Head pitch motor", new Runnable() {
                    @Override
                    public void run() {
                        headEnabled = true;
                        next.run();
                    }
                }, completion));
            }
        };
        BuddySDK.USB.enableNoMove(ENABLE, new EnabledRsp("Head yaw motor", enablePitch, completion));
    }

    private void ensureWheels(final Runnable next, final CommandHandler.Completion completion) {
        if (wheelsEnabled) {
            next.run();
            return;
        }
        BuddySDK.USB.enableWheels(1, 1, new IUsbCommadRsp.Stub() {
            @Override
            public void onSuccess(String message) {
                wheelsEnabled = true;
                next.run();
            }

            @Override
            public void onFailed(String error) {
                Log.w(TAG, "enableWheels failed: " + error);
                if (completion != null) {
                    completion.fail("Wheels could not be enabled: " + error);
                }
            }
        });
    }

    @Override
    public void prepareDocking() {
        // The station is found over Bluetooth. Switched on here, BuddyOS does not have to ask somebody to.
        BluetoothAdapter bluetooth = BluetoothAdapter.getDefaultAdapter();
        if (bluetooth != null && !bluetooth.isEnabled()) {
            bluetooth.enable();
        }
        // The routine drives the motors itself and leaves them disabled when it stops.
        wheelsEnabled = false;
        headEnabled = false;
    }

    @Override
    public Docking startDocking(final Docking.Listener listener) {
        final Task task = BuddySDK.Companion.createTask(DOCKING_TASK, new TaskParameters(), DOCKING_RESOURCES);
        task.start(new TaskCallback() {
            @Override
            public void onStarted() {
                Log.i(TAG, "docking started");
            }

            @Override
            public void onSuccess(String message) {
                Log.i(TAG, "docking finished: " + message);
                listener.onFinished();
            }

            @Override
            public void onCancel() {
                listener.onFailed("BuddyOS cancelled the docking");
            }

            @Override
            public void onError(String error) {
                Log.w(TAG, "docking failed: " + error);
                listener.onFailed(error);
            }

            @Override
            public void onIntermediateResult(String result) {
                Log.i(TAG, "docking: " + result);
            }
        });
        return new Docking() {
            @Override
            public void stop() {
                task.stop();
            }
        };
    }

    @Override
    public boolean isCharging() {
        try {
            return BuddySDK.Sensors.Battery().isCharging();
        } catch (RuntimeException error) {
            Log.d(TAG, "charging state not available yet: " + error);
            return false;
        }
    }

    @Override
    public void releaseCamera() throws InterruptedException {
        CountDownLatch answered = new CountDownLatch(1);
        try {
            BuddySDK.Vision.stopCamera(WIDE_ANGLE_CAMERA, new VisionRsp("release camera", answered));
        } catch (RuntimeException error) {
            // The vision service may not be ready. Opening the camera is still worth a try.
            Log.w(TAG, "camera release failed: " + error.getMessage());
            return;
        }
        if (!answered.await(CAMERA_RELEASE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            Log.w(TAG, "no answer to the camera release");
        }
    }

    @Override
    public void restoreCamera() {
        try {
            BuddySDK.Vision.startCamera(WIDE_ANGLE_CAMERA, new VisionRsp("restore camera", new CountDownLatch(1)));
        } catch (RuntimeException error) {
            Log.w(TAG, "camera restore failed: " + error.getMessage());
        }
    }

    @Override
    public int batteryPercent() {
        return BuddySDK.Sensors.Battery().getBatteryLevel();
    }

    /** For robot calls nobody waits on. */
    private static final class LoggingCompletion implements CommandHandler.Completion {
        private final String what;

        LoggingCompletion(String what) {
            this.what = what;
        }

        @Override
        public void succeed() {
        }

        @Override
        public void fail(String message) {
            Log.w(TAG, what + " failed: " + message);
        }
    }

    /** Runs the next step once a motor reports it is enabled. completion is null for live control. */
    private static final class EnabledRsp extends IUsbCommadRsp.Stub {
        private final String motor;
        private final Runnable next;
        private final CommandHandler.Completion completion;

        EnabledRsp(String motor, Runnable next, CommandHandler.Completion completion) {
            this.motor = motor;
            this.next = next;
            this.completion = completion;
        }

        @Override
        public void onSuccess(String message) throws RemoteException {
            next.run();
        }

        @Override
        public void onFailed(String error) throws RemoteException {
            Log.w(TAG, motor + " could not be enabled: " + error);
            if (completion != null) {
                completion.fail(motor + " could not be enabled: " + error);
            }
        }
    }

    /** For calls that are done as soon as the board acknowledges them. */
    private static final class AnswerRsp extends IUsbCommadRsp.Stub {
        private final String what;
        private final CommandHandler.Completion completion;

        AnswerRsp(String what, CommandHandler.Completion completion) {
            this.what = what;
            this.completion = completion;
        }

        @Override
        public void onSuccess(String message) throws RemoteException {
            completion.succeed();
        }

        @Override
        public void onFailed(String error) throws RemoteException {
            completion.fail(what + " failed: " + error);
        }
    }

    /** For calls nobody waits on. Failures still leave a trace. */
    private static final class LoggingRsp extends IUsbCommadRsp.Stub {
        private final String what;

        LoggingRsp(String what) {
            this.what = what;
        }

        @Override
        public void onSuccess(String message) throws RemoteException {
        }

        @Override
        public void onFailed(String error) throws RemoteException {
            Log.w(TAG, what + " failed: " + error);
        }
    }

    /**
     * Moves are acknowledged twice: "OK" when started and an xxx_MOVE_FINISHED message at the end
     * (guide, actuators). Only the second one continues the chain.
     */
    private static final class FinishedRsp extends IUsbCommadRsp.Stub {
        private final String finishedMessage;
        private final Runnable onFinished;
        private final CommandHandler.Completion completion;

        FinishedRsp(String finishedMessage, Runnable onFinished, CommandHandler.Completion completion) {
            this.finishedMessage = finishedMessage;
            this.onFinished = onFinished;
            this.completion = completion;
        }

        @Override
        public void onSuccess(String message) throws RemoteException {
            if (finishedMessage.equals(message)) {
                onFinished.run();
            } else if (message != null && message.contains(CANCELED_MARKER)) {
                completion.fail("Interrupted by another movement or a stop");
            } else if (!ACK_OK.equals(message)) {
                Log.d(TAG, "move ack: " + message);
            }
        }

        @Override
        public void onFailed(String error) throws RemoteException {
            completion.fail("Move failed: " + error);
        }
    }

    private static final class VisionRsp extends IVisionRsp.Stub {
        private final String what;
        private final CountDownLatch answered;

        VisionRsp(String what, CountDownLatch answered) {
            this.what = what;
            this.answered = answered;
        }

        @Override
        public void onSuccess(String message) throws RemoteException {
            answered.countDown();
        }

        @Override
        public void onFailed(String error) throws RemoteException {
            Log.w(TAG, what + " failed: " + error);
            answered.countDown();
        }
    }
}
