package com.ctos.buddy.link.follow;

/** What following needs from the robot. */
public interface FollowHardware {
    /** Faces forward and a little up, so that the camera and the wheels point the same way. */
    void lookAhead(double pitchDegrees);

    /** Speeds are reached faster than in live drive. */
    void driveFollowing(double linearMetersPerSecond, double angularRadiansPerSecond);

    void stopWheels();

    /** Null while the sensors cannot be read. */
    Surroundings surroundings();

    boolean isCharging();

    /** Battery level 0..100, or -1 when unknown. */
    int batteryPercent();
}
