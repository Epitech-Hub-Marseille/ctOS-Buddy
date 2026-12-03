package com.ctos.buddy.link;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dead-man timer for live control. Checks the wheels and the head on a fixed interval and stops
 * what is still moving after its stream of commands ended, for example because the operator lost
 * the connection.
 */
public final class MotionWatchdog {
    public static final long CHECK_INTERVAL_MS = 100;

    private final DriveSafety wheels;
    private final DriveSafety head;
    private final Supplier<RobotActions> robotSource;
    private final Consumer<String> eventLog;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

    public MotionWatchdog(DriveSafety wheels, DriveSafety head, Supplier<RobotActions> robotSource,
                          Consumer<String> eventLog) {
        this.wheels = wheels;
        this.head = head;
        this.robotSource = robotSource;
        this.eventLog = eventLog;
    }

    public void start() {
        timer.scheduleWithFixedDelay(this::check, CHECK_INTERVAL_MS, CHECK_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        timer.shutdownNow();
    }

    /** Package visible so tests can drive the clock instead of waiting. */
    void check(long nowMs) {
        RobotActions robot = robotSource.get();
        boolean wheelsLost = wheels.shouldStop(nowMs);
        boolean headLost = head.shouldStop(nowMs);
        if (robot == null) {
            return;
        }
        if (wheelsLost) {
            robot.stopWheels();
            eventLog.accept("Drive stream lost, wheels stopped");
        }
        if (headLost) {
            robot.stopHead();
            eventLog.accept("Head stream lost, head stopped");
        }
    }

    private void check() {
        check(System.currentTimeMillis());
    }
}
