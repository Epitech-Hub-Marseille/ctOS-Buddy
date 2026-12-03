package com.ctos.buddy.link;

import com.google.gson.JsonObject;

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

    /** Immediate stop of the wheels. */
    void stopWheels();

    /** Turns the head to angles in degrees. A null angle leaves that axis where it is. */
    void moveHead(Double yawDegrees, Double pitchDegrees, CommandHandler.Completion completion);

    /** Live control in degrees a second, positive is right and up. Zero stops that axis. */
    void driveHead(double yawSpeed, double pitchSpeed);

    void stopHead();

    void setLeds(LedRequest request, CommandHandler.Completion completion);

    void ledsOff(CommandHandler.Completion completion);

    void setVolume(int percent, CommandHandler.Completion completion);

    void stopSpeaking();

    /** Switches on what docking needs, a moment before startDocking. */
    void prepareDocking();

    /** Starts the docking routine, which drives the robot on its own until stopped or finished. */
    Docking startDocking(Docking.Listener listener);

    boolean isCharging();

    /** Adds what the sensors read right now to the telemetry metrics. */
    void addReadings(JsonObject metrics);

    /** Battery level 0..100, or -1 when unknown. */
    int batteryPercent();
}
