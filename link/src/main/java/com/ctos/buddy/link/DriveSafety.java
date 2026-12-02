package com.ctos.buddy.link;

/**
 * Safety rules for live drive control. A remote operator can lose the connection mid-move, so the
 * robot must stop by itself when the stream of drive commands stops. Pure logic, the app calls it
 * from a timer and turns a "stop" answer into an emergency stop.
 */
public final class DriveSafety {
    /** Console sends drive at about 10 Hz. Three missed commands count as a lost operator. */
    public static final long COMMAND_TIMEOUT_MS = 500;

    private long lastDriveAtMs = -1;
    private boolean moving = false;

    public static double clamp(double value, double limit) {
        return Math.max(-limit, Math.min(limit, value));
    }

    /** Records a drive command. Returns the speeds to apply, already limited to what the contract allows. */
    public synchronized double[] onDrive(double linear, double angular, long nowMs) {
        double safeLinear = clamp(linear, ActionDefinitions.MAX_LINEAR_SPEED);
        double safeAngular = clamp(angular, ActionDefinitions.MAX_ANGULAR_SPEED);
        lastDriveAtMs = nowMs;
        moving = safeLinear != 0 || safeAngular != 0;
        return new double[] {safeLinear, safeAngular};
    }

    /** True once, when the robot is moving and no drive command arrived within the timeout. */
    public synchronized boolean shouldStop(long nowMs) {
        if (!moving || nowMs - lastDriveAtMs < COMMAND_TIMEOUT_MS) {
            return false;
        }
        moving = false;
        return true;
    }

    /** The controller left or the link dropped: stop at the next check. */
    public synchronized void forceStopOnNextCheck() {
        lastDriveAtMs = Long.MIN_VALUE / 2;
    }
}
