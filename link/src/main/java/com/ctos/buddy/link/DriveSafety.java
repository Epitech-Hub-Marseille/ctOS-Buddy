package com.ctos.buddy.link;

/**
 * Safety rules for live control of the wheels or the head. A remote operator can lose the connection
 * mid-move, so the robot must stop by itself when the stream of commands stops. Pure logic, one
 * instance per thing that moves, and MotionWatchdog turns a "stop" answer into a stop call.
 */
public final class DriveSafety {
    /** Console sends live control at about 10 Hz. Several missed commands mean a lost operator. */
    public static final long COMMAND_TIMEOUT_MS = 500;
    /** The most the wheels of the robot take. Higher than live drive, or a person leaves the picture. */
    public static final double MAX_FOLLOW_ANGULAR_SPEED = 1.4;

    private long lastCommandAtMs = -1;
    private boolean moving = false;

    public static double clamp(double value, double limit) {
        return clamp(value, -limit, limit);
    }

    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Records a drive command. Returns the speeds to apply, already limited to what the contract allows. */
    public double[] onDrive(double linear, double angular, long nowMs) {
        double safeLinear = clamp(linear, ActionDefinitions.MAX_LINEAR_SPEED);
        double safeAngular = clamp(angular, ActionDefinitions.MAX_ANGULAR_SPEED);
        onCommand(safeLinear != 0 || safeAngular != 0, nowMs);
        return new double[] {safeLinear, safeAngular};
    }

    /** Like onDrive, for following, which may turn faster than an operator. */
    public double[] onFollow(double linear, double angular, long nowMs) {
        double safeLinear = clamp(linear, ActionDefinitions.MAX_LINEAR_SPEED);
        double safeAngular = clamp(angular, MAX_FOLLOW_ANGULAR_SPEED);
        onCommand(safeLinear != 0 || safeAngular != 0, nowMs);
        return new double[] {safeLinear, safeAngular};
    }

    /** Records a live head command. Returns the speeds to apply. */
    public double[] onHead(double yawSpeed, double pitchSpeed, long nowMs) {
        double safeYaw = clamp(yawSpeed, ActionDefinitions.MAX_HEAD_YAW_SPEED);
        double safePitch = clamp(pitchSpeed, ActionDefinitions.MAX_HEAD_PITCH_SPEED);
        onCommand(safeYaw != 0 || safePitch != 0, nowMs);
        return new double[] {safeYaw, safePitch};
    }

    private synchronized void onCommand(boolean isMoving, long nowMs) {
        lastCommandAtMs = nowMs;
        moving = isMoving;
    }

    /** True once, when the robot is moving and no command arrived within the timeout. */
    public synchronized boolean shouldStop(long nowMs) {
        if (!moving || nowMs - lastCommandAtMs < COMMAND_TIMEOUT_MS) {
            return false;
        }
        moving = false;
        return true;
    }

    /** The controller left or the link dropped: stop at the next check. */
    public synchronized void forceStopOnNextCheck() {
        lastCommandAtMs = Long.MIN_VALUE / 2;
    }
}
