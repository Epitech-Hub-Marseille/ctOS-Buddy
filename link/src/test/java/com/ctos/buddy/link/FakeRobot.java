package com.ctos.buddy.link;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records what the handler asked of the robot. Orders finish at once, like a very fast Buddy. */
final class FakeRobot implements RobotActions {
    final List<String> calls = new CopyOnWriteArrayList<>();
    volatile String failNextWith;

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
        finish(completion);
    }

    @Override
    public void drive(double linear, double angular) {
        calls.add("drive:" + linear + "," + angular);
    }

    @Override
    public void emergencyStop() {
        calls.add("stop");
    }

    @Override
    public int batteryPercent() {
        return 77;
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
