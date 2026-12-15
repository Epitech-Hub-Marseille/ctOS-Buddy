package com.ctos.buddy.link.nav;

/** Where the robot is on the map of the building, in metres of its level and degrees counter-clockwise from +x. */
public final class Pose {
    public static final String UNKNOWN = "unknown";

    public final String level;
    public final double x;
    public final double y;
    public final double headingDegrees;
    /** 0 to 1. */
    public final double confidence;
    /** Where the position comes from: dock, operator, landmark, dead_reckoning or unknown. */
    public final String source;

    public Pose(String level, double x, double y, double headingDegrees, double confidence, String source) {
        this.level = level;
        this.x = x;
        this.y = y;
        this.headingDegrees = headingDegrees;
        this.confidence = confidence;
        this.source = source;
    }

    public boolean isKnown() {
        return !UNKNOWN.equals(source);
    }

    /** Degrees to turn, counter-clockwise, to face the point. -180 to 180. */
    public double turnToFace(double targetX, double targetY) {
        double bearing = Math.toDegrees(Math.atan2(targetY - y, targetX - x));
        return normalise(bearing - headingDegrees);
    }

    public double distanceTo(double targetX, double targetY) {
        return Math.hypot(targetX - x, targetY - y);
    }

    public static double normalise(double degrees) {
        double result = degrees % 360;
        if (result > 180) {
            result -= 360;
        } else if (result <= -180) {
            result += 360;
        }
        return result;
    }
}
