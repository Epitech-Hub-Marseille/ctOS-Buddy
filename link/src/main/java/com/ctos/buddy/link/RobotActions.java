package com.ctos.buddy.link;

/**
 * What the link needs from the robot. The Android app implements it with the Buddy SDK
 * (BuddyRobot), tests and the JVM simulator implement it with a fake.
 */
public interface RobotActions {
    void speak(String text, CommandHandler.Completion completion);

    void setMood(String mood, CommandHandler.Completion completion);

    /** Rotate first, then move straight. Positive turn is counter-clockwise, as in the SDK. */
    void moveBy(double forwardMeters, double turnDegrees, CommandHandler.Completion completion);

    /** Live control. Speeds are already limited by DriveSafety. */
    void drive(double linearMetersPerSecond, double angularRadiansPerSecond);

    void emergencyStop();

    /** Battery level 0..100, or -1 when unknown. */
    int batteryPercent();
}
