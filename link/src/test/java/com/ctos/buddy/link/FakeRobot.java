package com.ctos.buddy.link;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records what the handler asked of the robot. Orders finish at once, like a very fast Buddy. */
final class FakeRobot implements RobotActions {
    final List<String> calls = new CopyOnWriteArrayList<>();
    volatile String failNextWith;
    volatile boolean isCharging;
    /** A move that never ends, as if the robot was still on its way. */
    volatile boolean isStalling;
    volatile int battery = 77;
    volatile Docking.Listener dockingListener;

    @Override
    public void speak(String text, CommandHandler.Completion completion) {
        calls.add("speak:" + text);
        finish(completion);
    }

    @Override
    public void setMood(String mood, CommandHandler.Completion completion) {
        calls.add("mood:" + mood);
        finish(completion);
    }

    @Override
    public void moveBy(double forwardMeters, double turnDegrees, CommandHandler.Completion completion) {
        calls.add("move:" + forwardMeters + "," + turnDegrees);
        if (!isStalling) {
            finish(completion);
        }
    }

    @Override
    public void drive(double linear, double angular) {
        calls.add("drive:" + linear + "," + angular);
    }

    @Override
    public void stopWheels() {
        calls.add("stop");
    }

    @Override
    public void moveHead(Double yawDegrees, Double pitchDegrees, CommandHandler.Completion completion) {
        calls.add("headTo:" + yawDegrees + "," + pitchDegrees);
        finish(completion);
    }

    @Override
    public void driveHead(double yawSpeed, double pitchSpeed) {
        calls.add("head:" + yawSpeed + "," + pitchSpeed);
    }

    @Override
    public void stopHead() {
        calls.add("headStop");
    }

    @Override
    public void setLeds(LedRequest request, CommandHandler.Completion completion) {
        calls.add("leds:" + request.target + "," + request.hexColor + "," + request.effect + "," + request.periodMs);
        finish(completion);
    }

    @Override
    public void ledsOff(CommandHandler.Completion completion) {
        calls.add("ledsOff");
        finish(completion);
    }

    @Override
    public void setVolume(int percent, CommandHandler.Completion completion) {
        calls.add("volume:" + percent);
        finish(completion);
    }

    @Override
    public void stopSpeaking() {
        calls.add("hush");
    }

    @Override
    public void addReadings(JsonObject metrics) {
        metrics.addProperty("headYawDeg", 0);
    }

    @Override
    public int batteryPercent() {
        return battery;
    }

    Runnable duringDockingStop = () -> { };

    @Override
    public void prepareDocking() {
        calls.add("prepareDocking");
    }

    @Override
    public Docking startDocking(Docking.Listener listener) {
        calls.add("dock:start");
        dockingListener = listener;
        return () -> {
            calls.add("dock:stop");
            duringDockingStop.run();
        };
    }

    @Override
    public boolean isCharging() {
        return isCharging;
    }

    boolean saw(String prefix) {
        for (String call : calls) {
            if (call.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private void finish(CommandHandler.Completion completion) {
        if (failNextWith != null) {
            String message = failNextWith;
            failNextWith = null;
            completion.fail(message);
        } else {
            completion.succeed();
        }
    }
}
