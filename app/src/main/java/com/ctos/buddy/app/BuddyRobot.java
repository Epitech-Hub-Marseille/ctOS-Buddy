package com.ctos.buddy.app;

import android.graphics.Bitmap;
import android.os.RemoteException;
import android.util.Log;
import com.bfr.buddy.speech.shared.ITTSCallback;
import com.bfr.buddy.ui.shared.FacialExpression;
import com.bfr.buddy.ui.shared.LabialExpression;
import com.bfr.buddy.usb.shared.IUsbCommadRsp;
import com.bfr.buddysdk.BuddySDK;
import com.ctos.buddy.link.CommandHandler;
import com.ctos.buddy.link.RobotActions;

/**
 * The only class that calls the Buddy SDK (user guide 2.4, chapter 8). Only use it after
 * onSDKReady. Compiles against SDK 2.4.4.
 */
final class BuddyRobot implements RobotActions, CameraSource {
    private static final String TAG = "BuddyRobot";
    private static final double MOOD_SPEED = 0.5;
    private static final float TURN_SPEED_DEGREES_PER_SECOND = 60f;
    private static final float MOVE_SPEED_METERS_PER_SECOND = 0.3f;
    private static final float MAX_ACCELERATION = 0.5f;
    private static final String WHEEL_MOVE_FINISHED = "WHEEL_MOVE_FINISHED";
    private static final String ACK_OK = "OK";

    private boolean wheelsEnabled = false;

    BuddyRobot() {
        // Downloads the TTS licence on first use, needed before speaking.
        BuddySDK.Speech.loadReadSpeaker();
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
        switch (mood) {
            case "happy":
                return FacialExpression.HAPPY;
            case "sad":
                return FacialExpression.SAD;
            case "surprised":
                return FacialExpression.SURPRISED;
            case "sleepy":
                return FacialExpression.TIRED;
            case "angry":
                return FacialExpression.ANGRY;
            default:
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
        BuddySDK.USB.rotateBuddy(speed, (float) Math.abs(turnDegrees), new FinishedRsp(move, completion));
    }

    private void moveStraight(double forwardMeters, CommandHandler.Completion completion) {
        if (forwardMeters == 0) {
            completion.succeed();
            return;
        }
        float speed = (float) Math.copySign(MOVE_SPEED_METERS_PER_SECOND, forwardMeters);
        BuddySDK.USB.moveBuddy(speed, (float) Math.abs(forwardMeters), new FinishedRsp(new Runnable() {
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
    public void emergencyStop() {
        BuddySDK.USB.emergencyStopMotors(null);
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
    public Bitmap captureFrame() {
        try {
            return BuddySDK.Vision.getGrandAngleFrame();
        } catch (IllegalStateException error) {
            // Thrown while the vision service is not ready. Uncaught, it would end the whole app.
            Log.w(TAG, "camera frame unavailable: " + error.getMessage());
            return null;
        }
    }

    @Override
    public int batteryPercent() {
        return BuddySDK.Sensors.Battery().getBatteryLevel();
    }

    /**
     * Moves are acknowledged twice: "OK" when started and "WHEEL_MOVE_FINISHED" at the end
     * (guide, wheels). Only the second one continues the chain.
     */
    private static final class FinishedRsp extends IUsbCommadRsp.Stub {
        private final Runnable onFinished;
        private final CommandHandler.Completion completion;

        FinishedRsp(Runnable onFinished, CommandHandler.Completion completion) {
            this.onFinished = onFinished;
            this.completion = completion;
        }

        @Override
        public void onSuccess(String message) throws RemoteException {
            if (WHEEL_MOVE_FINISHED.equals(message)) {
                onFinished.run();
            } else if (!ACK_OK.equals(message)) {
                Log.d(TAG, "move ack: " + message);
            }
        }

        @Override
        public void onFailed(String error) throws RemoteException {
            completion.fail("Move failed: " + error);
        }
    }
}
