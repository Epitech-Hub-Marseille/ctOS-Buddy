package com.ctos.buddy.link.follow;

final class FakeHardware implements FollowHardware {
    Surroundings surroundings = Scene.clear();
    boolean isCharging;
    int battery = 80;
    double linear;
    double angular;
    int stops;

    @Override
    public void lookAhead(double pitchDegrees) {
    }

    @Override
    public void driveFollowing(double linearMetersPerSecond, double angularRadiansPerSecond) {
        linear = linearMetersPerSecond;
        angular = angularRadiansPerSecond;
    }

    @Override
    public void stopWheels() {
        linear = 0;
        angular = 0;
        stops++;
    }

    @Override
    public Surroundings surroundings() {
        return surroundings;
    }

    @Override
    public boolean isCharging() {
        return isCharging;
    }

    @Override
    public int batteryPercent() {
        return battery;
    }
}
