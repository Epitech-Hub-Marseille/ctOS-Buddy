package com.ctos.buddy.app;

import android.util.Log;
import com.ctos.buddy.link.RobotActions;

/**
 * Holds the robot while the activity is alive. The Buddy SDK is only usable between the
 * activity's onSDKReady and onPause (guide, section 6), but the link service must outlive the
 * activity. While nothing is registered, commands fail with a clear message instead of crashing.
 */
final class RobotHost {
    private static final String TAG = "RobotHost";
    private static volatile BuddyRobot robot;

    private RobotHost() {
    }

    static void register(BuddyRobot buddy) {
        robot = buddy;
        Log.i(TAG, "robot attached");
        LinkStatusStore.get().setRobotReady(true);
    }

    static void unregister() {
        robot = null;
        Log.i(TAG, "robot detached, commands and camera wait for the activity");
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
