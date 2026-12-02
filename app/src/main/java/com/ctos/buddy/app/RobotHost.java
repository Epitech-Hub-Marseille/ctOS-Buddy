package com.ctos.buddy.app;

import com.ctos.buddy.link.RobotActions;

/**
 * Holds the robot while the activity is alive. The Buddy SDK is only usable between the
 * activity's onSDKReady and onPause (guide, section 6), but the link service must outlive the
 * activity. While nothing is registered, commands fail with a clear message instead of crashing.
 */
final class RobotHost {
    private static volatile BuddyRobot robot;

    private RobotHost() {
    }

    static void register(BuddyRobot buddy) {
        robot = buddy;
        LinkStatusStore.get().setRobotReady(true);
    }

    static void unregister() {
        robot = null;
        LinkStatusStore.get().setRobotReady(false);
    }

    /** Null when the activity is paused or the SDK is not ready yet. */
    static RobotActions current() {
        return robot;
    }

    static CameraSource camera() {
        return robot;
    }
}
