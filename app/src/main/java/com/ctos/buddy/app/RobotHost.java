package com.ctos.buddy.app;

import android.util.Log;
import com.ctos.buddy.link.RobotActions;
import com.ctos.buddy.link.follow.FollowHardware;

/**
 * Holds the robot while the activity is alive. The Buddy SDK is only usable between the
 * activity's onSDKReady and onPause (guide, section 6), but the link service must outlive the
 * activity. While nothing is registered, commands fail with a clear message instead of crashing.
 */
final class RobotHost {
    private static final String TAG = "RobotHost";
    private static volatile BuddyRobot robot;
    private static volatile Runnable beforeDetach;

    private RobotHost() {
    }

    static void register(BuddyRobot buddy) {
        robot = buddy;
        Log.i(TAG, "robot attached");
        LinkStatusStore.get().setRobotReady(true);
    }

    /** @param work runs while the robot can still be used, for what must not keep moving without it */
    static void setBeforeDetach(Runnable work) {
        beforeDetach = work;
    }

    static void unregister() {
        Runnable work = beforeDetach;
        if (robot != null && work != null) {
            work.run();
        }
        robot = null;
        Log.i(TAG, "robot detached, commands and camera wait for the activity");
        LinkStatusStore.get().setRobotReady(false);
    }

    /** Null when the activity is paused or the SDK is not ready yet. */
    static RobotActions current() {
        return robot;
    }

    static FollowHardware follower() {
        return robot;
    }

    static CameraSource camera() {
        return robot;
    }
}
