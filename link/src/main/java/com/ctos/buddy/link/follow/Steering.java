package com.ctos.buddy.link.follow;

import com.ctos.buddy.link.DriveSafety;

/**
 * Wheel speeds that bring the robot to a distance behind the followed person, facing them. It never
 * drives backwards: the back has one sensor and the camera does not see there.
 */
final class Steering {
    static final double KEPT_DISTANCE_METERS = 1.2;
    static final double MAX_LINEAR = 0.3;
    static final double MAX_ANGULAR = DriveSafety.MAX_FOLLOW_ANGULAR_SPEED;
    /** The motors do not turn the wheels below this. */
    private static final double MIN_LINEAR = 0.05;
    private static final double DISTANCE_SLACK_METERS = 0.2;
    private static final double BEARING_SLACK_DEGREES = 5;
    /** With the person further to the side the robot turns on the spot, like a tank, and does not drive. */
    private static final double PIVOT_ABOVE_DEGREES = 12;
    /** A turn on the spot goes on until the person is this close to straight ahead. */
    private static final double PIVOT_UNTIL_DEGREES = 6;
    /** A turn on the spot is never slower, or the last degrees take as long as the rest. */
    static final double MIN_PIVOT_ANGULAR = 0.8;
    private static final double LINEAR_PER_METER = 0.4;
    private static final double ANGULAR_PER_RADIAN = 1.8;
    /** Beyond this the person is near the edge of the picture and about to leave it. */
    private static final double EDGE_BEARING_DEGREES = 10;
    /** Added for every radian past the edge bearing. */
    private static final double EXTRA_ANGULAR_PER_RADIAN = 3.0;

    private Steering() {
    }

    /** Whether to turn on the spot. Two limits, so that it does not flip between turning and driving. */
    static boolean mustPivot(double bearingDegrees, boolean isPivoting) {
        double limit = isPivoting ? PIVOT_UNTIL_DEGREES : PIVOT_ABOVE_DEGREES;
        return Math.abs(bearingDegrees) > limit;
    }

    static double pivotAngular(double bearingDegrees) {
        double wanted = angular(bearingDegrees);
        return Math.copySign(Math.max(Math.abs(wanted), MIN_PIVOT_ANGULAR), wanted);
    }

    /** Radians a second, positive turns left, as the SDK counts. */
    static double angular(double bearingDegrees) {
        if (Math.abs(bearingDegrees) <= BEARING_SLACK_DEGREES) {
            return 0;
        }
        double offCentre = Math.abs(bearingDegrees);
        double pastEdge = Math.max(0, offCentre - EDGE_BEARING_DEGREES);
        double speed = Math.toRadians(offCentre) * ANGULAR_PER_RADIAN
                + Math.toRadians(pastEdge) * EXTRA_ANGULAR_PER_RADIAN;
        return -Math.signum(bearingDegrees) * Math.min(MAX_ANGULAR, speed);
    }

    /** Metres a second, forward only. */
    static double linear(double distanceMeters) {
        double excess = distanceMeters - KEPT_DISTANCE_METERS;
        if (excess <= DISTANCE_SLACK_METERS) {
            return 0;
        }
        return Math.max(MIN_LINEAR, Math.min(MAX_LINEAR, excess * LINEAR_PER_METER));
    }
}
