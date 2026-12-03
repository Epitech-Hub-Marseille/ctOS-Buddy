package com.ctos.buddy.link.follow;

/**
 * Wheel speeds that bring the robot to a distance behind the followed person, facing them. It never
 * drives backwards: the back has one sensor and the camera does not see there.
 */
final class Steering {
    static final double KEPT_DISTANCE_METERS = 1.2;
    static final double MAX_LINEAR = 0.3;
    static final double MAX_ANGULAR = 0.6;
    /** The motors do not turn the wheels below this. */
    private static final double MIN_LINEAR = 0.05;
    private static final double DISTANCE_SLACK_METERS = 0.2;
    private static final double BEARING_SLACK_DEGREES = 6;
    /** With the person further to the side the robot turns first and does not drive. */
    private static final double MAX_DRIVING_BEARING_DEGREES = 25;
    private static final double LINEAR_PER_METER = 0.4;
    private static final double ANGULAR_PER_RADIAN = 1.0;

    private Steering() {
    }

    /** Radians a second, positive turns left, as the SDK counts. */
    static double angular(double bearingDegrees) {
        if (Math.abs(bearingDegrees) <= BEARING_SLACK_DEGREES) {
            return 0;
        }
        double wanted = -Math.toRadians(bearingDegrees) * ANGULAR_PER_RADIAN;
        return Math.max(-MAX_ANGULAR, Math.min(MAX_ANGULAR, wanted));
    }

    /** Metres a second, forward only. */
    static double linear(double bearingDegrees, double distanceMeters) {
        double excess = distanceMeters - KEPT_DISTANCE_METERS;
        if (Math.abs(bearingDegrees) > MAX_DRIVING_BEARING_DEGREES || excess <= DISTANCE_SLACK_METERS) {
            return 0;
        }
        return Math.max(MIN_LINEAR, Math.min(MAX_LINEAR, excess * LINEAR_PER_METER));
    }
}
