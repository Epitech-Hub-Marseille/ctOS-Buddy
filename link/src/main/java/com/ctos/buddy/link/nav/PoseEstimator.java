package com.ctos.buddy.link.nav;

import com.google.gson.JsonObject;

/**
 * Keeps the position of the robot on the map by dead reckoning, and corrects it at fixes (decision 0025 of
 * ctos-api-contract). It is told what the robot did, not what the wheels measured: the encoders and the body IMU
 * have not been read on a robot yet. Confidence falls with every metre and every turn, and rises to its
 * level at a fix.
 */
public final class PoseEstimator {
    public static final double MIN_CONFIDENCE_TO_DRIVE = 0.3;
    static final double LOSS_PER_METRE = 0.01;
    static final double LOSS_PER_RADIAN = 0.02;
    /** A live drive command stands for this long at most, the dead-man timer stops the wheels after 500 ms. */
    static final long DRIVE_COMMAND_LIFE_MS = 600;

    public static final String DOCK = "dock";
    public static final String OPERATOR = "operator";
    public static final String LANDMARK = "landmark";
    public static final String DEAD_RECKONING = "dead_reckoning";

    private String level;
    private double x;
    private double y;
    private double heading;
    private double confidence;
    private String source = Pose.UNKNOWN;

    private Pose dock;
    private double driveLinear;
    private double driveAngular;
    private long driveAt;

    /** Where the charging station is. A robot that charges is there. */
    public synchronized void setDock(String level, double x, double y, double headingDegrees) {
        dock = new Pose(level, x, y, headingDegrees, 1, DOCK);
    }

    /** A known position: the dock, a person saying so, or a landmark such as a lift stop. */
    public synchronized void fix(String level, double x, double y, double headingDegrees, String source, double confidence) {
        this.level = level;
        this.x = x;
        this.y = y;
        this.heading = Pose.normalise(headingDegrees);
        this.source = source;
        this.confidence = Math.max(0, Math.min(1, confidence));
        driveLinear = 0;
        driveAngular = 0;
    }

    /** Called often. While the robot charges it is on its station. */
    public synchronized void onCharging(boolean isCharging) {
        if (isCharging && dock != null) {
            fix(dock.level, dock.x, dock.y, dock.headingDegrees, DOCK, 1);
        }
    }

    /** The robot turned first, then drove straight, as an order of move_to does. Positive turns are counter-clockwise. */
    public synchronized void moved(double forwardMeters, double turnDegrees) {
        if (!isKnown()) {
            return;
        }
        heading = Pose.normalise(heading + turnDegrees);
        double radians = Math.toRadians(heading);
        x += forwardMeters * Math.cos(radians);
        y += forwardMeters * Math.sin(radians);
        lose(Math.abs(forwardMeters) * LOSS_PER_METRE + Math.abs(Math.toRadians(turnDegrees)) * LOSS_PER_RADIAN);
    }

    /** The robot was stopped part way through a move, so it is somewhere within this distance of where it was going. */
    public synchronized void addDoubt(double meters) {
        lose(meters * LOSS_PER_METRE * 3);
    }

    /** A live drive command arrived. The one before it is counted up to now. */
    public synchronized void onDrive(double linear, double angular, long nowMs) {
        integrateDrive(nowMs);
        driveLinear = linear;
        driveAngular = angular;
        driveAt = nowMs;
    }

    /** The wheels were stopped. */
    public synchronized void onStopped(long nowMs) {
        integrateDrive(nowMs);
        driveLinear = 0;
        driveAngular = 0;
    }

    /** Counts a live drive that is still going, or whose stream ended, up to now. */
    public synchronized void tick(long nowMs) {
        integrateDrive(nowMs);
    }

    public synchronized Pose current() {
        if (!isKnown()) {
            return new Pose("", 0, 0, 0, 0, Pose.UNKNOWN);
        }
        return new Pose(level, x, y, heading, confidence, confidence < 0.999 && DOCK.equals(source) ? DEAD_RECKONING : source);
    }

    public synchronized void addReadings(JsonObject metrics) {
        Pose pose = current();
        metrics.addProperty("poseSource", pose.source);
        if (!pose.isKnown()) {
            return;
        }
        metrics.addProperty("poseLevel", pose.level);
        metrics.addProperty("poseX", Math.round(pose.x * 100) / 100.0);
        metrics.addProperty("poseY", Math.round(pose.y * 100) / 100.0);
        metrics.addProperty("poseHeadingDeg", Math.round(pose.headingDegrees));
        metrics.addProperty("poseConfidence", Math.round(pose.confidence * 100) / 100.0);
    }

    private boolean isKnown() {
        return !Pose.UNKNOWN.equals(source);
    }

    /** The angular speed is taken in rad/s, positive counter-clockwise. Its unit and sign on the robot are not verified. */
    private void integrateDrive(long nowMs) {
        if ((driveLinear == 0 && driveAngular == 0) || !isKnown()) {
            return;
        }
        long until = Math.min(nowMs, driveAt + DRIVE_COMMAND_LIFE_MS);
        double seconds = Math.max(0, until - driveAt) / 1000.0;
        driveAt = Math.max(driveAt, until);
        double turnDegrees = Math.toDegrees(driveAngular * seconds);
        double midHeading = Math.toRadians(heading + turnDegrees / 2);
        x += driveLinear * seconds * Math.cos(midHeading);
        y += driveLinear * seconds * Math.sin(midHeading);
        heading = Pose.normalise(heading + turnDegrees);
        lose(Math.abs(driveLinear * seconds) * LOSS_PER_METRE + Math.abs(driveAngular * seconds) * LOSS_PER_RADIAN);
        if (nowMs - until > 0) {
            driveLinear = 0;
            driveAngular = 0;
        }
    }

    private void lose(double amount) {
        confidence = Math.max(0, confidence - amount);
        if (!DEAD_RECKONING.equals(source) && amount > 0) {
            source = DEAD_RECKONING;
        }
    }
}
