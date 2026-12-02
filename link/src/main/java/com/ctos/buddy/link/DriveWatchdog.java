package com.ctos.buddy.link;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dead-man timer for live drive. Checks DriveSafety on a fixed interval and stops the robot when
 * the stream of drive commands has ended, for example because the operator lost connection.
 */
public final class DriveWatchdog {
    public static final long CHECK_INTERVAL_MS = 100;

    private final DriveSafety safety;
    private final Supplier<RobotActions> robotSource;
    private final Consumer<String> eventLog;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

    public DriveWatchdog(DriveSafety safety, Supplier<RobotActions> robotSource, Consumer<String> eventLog) {
        this.safety = safety;
        this.robotSource = robotSource;
        this.eventLog = eventLog;
    }

    public void start() {
        timer.scheduleWithFixedDelay(this::check, CHECK_INTERVAL_MS, CHECK_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        timer.shutdownNow();
    }

    private void check() {
        if (!safety.shouldStop(System.currentTimeMillis())) {
            return;
        }
        RobotActions robot = robotSource.get();
        if (robot != null) {
            robot.emergencyStop();
            eventLog.accept("Drive stream lost, robot stopped");
        }
    }
}
