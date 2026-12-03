package com.ctos.buddy.link;

/** Builds the pieces a command handler needs, with parking that reports to nobody. */
final class Handlers {
    private Handlers() {
    }

    static AutoPark park(FakeRobot robot, AutoPark.Settings settings) {
        return new AutoPark(() -> robot, settings, new AutoPark.Listener() {
            @Override
            public void onParkingStarted() {
            }

            @Override
            public void onParkingEnded(String outcome) {
            }
        }, Runnable::run);
    }
}
