package com.ctos.buddy.link;

import com.google.gson.JsonObject;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Brings the robot back to its charging station, on request or by itself when the battery runs low
 * and nobody is using it. The driving is done by the BuddyOS docking routine. That routine drives off
 * the station again once the battery is full, so it is stopped as soon as charging is confirmed.
 *
 * <p>Pure logic: the caller supplies the clock through tick().
 *
 * <p>BuddyOS does not return from stopping the routine until its answer has been received, and the
 * routine is stopped while this object is locked. The answers are therefore only handed to another
 * thread: handling them on the thread BuddyOS calls on would deadlock.
 */
public final class AutoPark {
    /** Time for the video to hand the camera back before the routine needs it. */
    public static final long CAMERA_HANDOVER_MS = 3_000;
    public static final long CHARGE_CONFIRM_MS = 5_000;
    public static final long CHARGE_VERIFY_MS = 10_000;
    public static final long PARKING_TIMEOUT_MS = 4 * 60_000;
    /** The conditions for an automatic return must hold this long, sensors read zero right after start. */
    public static final long IDLE_BEFORE_AUTOMATIC_MS = 30_000;
    public static final long RETRY_AFTER_MS = 10 * 60_000;
    /** After this many failures in a row the robot stops trying on its own. */
    public static final int MAX_FAILURES = 3;
    public static final int MIN_THRESHOLD_PERCENT = 5;
    public static final int MAX_THRESHOLD_PERCENT = 80;
    public static final int DEFAULT_THRESHOLD_PERCENT = 20;
    private static final long NOT_SINCE = -1;

    /** Kept across restarts by the app. */
    public interface Settings {
        boolean isAutomatic();

        int thresholdPercent();

        void save(boolean isAutomatic, int thresholdPercent);
    }

    /** Called when the robot starts and stops moving on its own account. */
    public interface Listener {
        void onParkingStarted();

        void onParkingEnded(String outcome);
    }

    private enum State { AWAY, RETURNING, VERIFYING, PARKED, FAILED }

    private final Supplier<RobotActions> robotSource;
    private final Settings settings;
    private final Listener listener;
    private final Executor answers;
    private State state = State.AWAY;
    private Docking routine;
    /** Tells late answers of an earlier routine apart from those of the current one. */
    private int run;
    private long startedAt;
    private long chargingSince = NOT_SINCE;
    private long verifyingSince;
    private long eligibleSince = NOT_SINCE;
    private long noAutomaticBefore;
    private int failures;
    private String failure = "";

    /** @param answers runs what the docking routine reports, on a thread other than the reporting one */
    public AutoPark(Supplier<RobotActions> robotSource, Settings settings, Listener listener, Executor answers) {
        this.robotSource = robotSource;
        this.settings = settings;
        this.listener = listener;
        this.answers = answers;
    }

    /** An operator asks the robot to park. Returns why it cannot, or null when it is on its way or there. */
    public synchronized String request(long now) {
        if (isActive()) {
            return null;
        }
        RobotActions robot = robotSource.get();
        if (robot == null) {
            return "Robot is not ready, the Buddy app is paused or still starting";
        }
        failures = 0;
        if (robot.isCharging()) {
            state = State.PARKED;
        } else {
            begin(robot, now);
        }
        return null;
    }

    /** An operator stops the return or takes over the movement. Automatic returns wait a while after it. */
    public synchronized void cancel(long now) {
        if (!isActive()) {
            return;
        }
        stopRoutine();
        state = State.AWAY;
        noAutomaticBefore = now + RETRY_AFTER_MS;
        listener.onParkingEnded("Return to base cancelled");
    }

    public synchronized void configure(boolean isAutomatic, int thresholdPercent) {
        settings.save(isAutomatic, thresholdPercent);
        failures = 0;
        noAutomaticBefore = 0;
        eligibleSince = NOT_SINCE;
    }

    public synchronized boolean isActive() {
        return state == State.RETURNING || state == State.VERIFYING;
    }

    /** @param isInUse somebody controls or watches the robot, so it must not drive off on its own */
    public synchronized void tick(long now, boolean isInUse) {
        RobotActions robot = robotSource.get();
        if (robot != null && robot.isCharging()) {
            failures = 0;
        }
        switch (state) {
            case RETURNING:
                continueReturn(robot, now);
                break;
            case VERIFYING:
                verify(robot, now);
                break;
            case PARKED:
                if (robot != null && !robot.isCharging()) {
                    state = State.AWAY;
                }
                break;
            default:
                considerAutomaticReturn(robot, now, isInUse);
        }
    }

    public synchronized void addReadings(JsonObject metrics) {
        metrics.addProperty("parking", describe());
        metrics.addProperty("autoPark", settings.isAutomatic() ? "on" : "off");
        metrics.addProperty("autoParkBelowPercent", settings.thresholdPercent());
    }

    private String describe() {
        switch (state) {
            case RETURNING:
            case VERIFYING:
                return "returning";
            case PARKED:
                return "parked";
            case FAILED:
                return "failed: " + failure;
            default:
                return "away";
        }
    }

    private void considerAutomaticReturn(RobotActions robot, long now, boolean isInUse) {
        boolean isEligible = settings.isAutomatic() && !isInUse && robot != null && !robot.isCharging()
                && robot.batteryPercent() > 0 && robot.batteryPercent() <= settings.thresholdPercent()
                && failures < MAX_FAILURES && now >= noAutomaticBefore;
        if (!isEligible) {
            eligibleSince = NOT_SINCE;
        } else if (eligibleSince == NOT_SINCE) {
            eligibleSince = now;
        } else if (now - eligibleSince >= IDLE_BEFORE_AUTOMATIC_MS) {
            begin(robot, now);
        }
    }

    private void begin(RobotActions robot, long now) {
        state = State.RETURNING;
        startedAt = now;
        chargingSince = NOT_SINCE;
        eligibleSince = NOT_SINCE;
        routine = null;
        run++;
        robot.prepareDocking();
        listener.onParkingStarted();
    }

    private void continueReturn(RobotActions robot, long now) {
        if (now - startedAt >= PARKING_TIMEOUT_MS) {
            fail("not parked within " + PARKING_TIMEOUT_MS / 60_000 + " minutes", now);
        } else if (routine == null) {
            if (robot != null && now - startedAt >= CAMERA_HANDOVER_MS) {
                startRoutine(robot, now);
            }
        } else if (robot == null || !robot.isCharging()) {
            chargingSince = NOT_SINCE;
        } else if (chargingSince == NOT_SINCE) {
            chargingSince = now;
        } else if (now - chargingSince >= CHARGE_CONFIRM_MS) {
            startVerifying(now);
        }
    }

    private void startRoutine(RobotActions robot, long now) {
        final int thisRun = run;
        try {
            Docking started = robot.startDocking(new Docking.Listener() {
                @Override
                public void onFinished() {
                    answers.execute(() -> routineFinished(thisRun, System.currentTimeMillis()));
                }

                @Override
                public void onFailed(String reason) {
                    answers.execute(() -> routineFailed(thisRun, reason, System.currentTimeMillis()));
                }
            });
            if (thisRun == run && state == State.RETURNING) {
                routine = started;
            } else {
                started.stop(); // it already answered while starting
            }
        } catch (RuntimeException error) {
            fail("docking could not start: " + error.getMessage(), now);
        }
    }

    synchronized void routineFinished(int finishedRun, long now) {
        if (finishedRun != run || state != State.RETURNING) {
            return;
        }
        RobotActions robot = robotSource.get();
        if (robot != null && robot.isCharging()) {
            startVerifying(now);
        } else {
            fail("docking ended without charging", now);
        }
    }

    synchronized void routineFailed(int failedRun, String reason, long now) {
        if (failedRun == run && state == State.RETURNING) {
            fail(reason, now);
        }
    }

    private void startVerifying(long now) {
        stopRoutine();
        state = State.VERIFYING;
        verifyingSince = now;
    }

    /** Stopping the routine must leave the robot charging, otherwise it is not parked. */
    private void verify(RobotActions robot, long now) {
        if (robot != null && !robot.isCharging()) {
            fail("charging stopped after docking", now);
        } else if (now - verifyingSince >= CHARGE_VERIFY_MS) {
            state = State.PARKED;
            listener.onParkingEnded("Parked on the base");
        }
    }

    private void fail(String reason, long now) {
        stopRoutine();
        state = State.FAILED;
        failure = reason;
        failures++;
        noAutomaticBefore = now + RETRY_AFTER_MS;
        String pause = failures >= MAX_FAILURES ? ", automatic return paused" : "";
        listener.onParkingEnded("Parking failed: " + reason + pause);
    }

    private void stopRoutine() {
        run++;
        if (routine != null) {
            routine.stop();
            routine = null;
        }
    }
}
