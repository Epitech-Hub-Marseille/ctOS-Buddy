package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.util.Log;
import com.ctos.buddy.link.DriveSafety;
import com.ctos.buddy.link.follow.Follow;
import com.ctos.buddy.link.people.PeopleRegistry;
import com.ctos.buddy.link.sound.Effect;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Runs the follow logic of the link on its own clock and reports what it does on the robot screen. */
final class Following {
    private static final String TAG = "Following";
    private static final long TICK_MS = 100;

    final Follow follow;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor();
    private final LinkStatusStore status = LinkStatusStore.get();
    private volatile Runnable afterwards = () -> {
    };

    private final RobotSounds sounds;

    Following(PeopleRegistry registry, DriveSafety wheels, RobotSounds sounds) {
        this.sounds = sounds;
        follow = new Follow(RobotHost::follower, registry, wheels, new Events());
        ticker.scheduleWithFixedDelay(this::tick, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
    }

    /** @param work run after the current run ended, on another thread than the one that ended it */
    void setAfterwards(Runnable work) {
        afterwards = work;
    }

    void close() {
        follow.stop("The link is closing");
        ticker.shutdown();
    }

    private void tick() {
        try {
            follow.tick(System.currentTimeMillis());
        } catch (RuntimeException error) {
            // An exception would end the schedule while the robot may be moving.
            Log.e(TAG, "following failed", error);
            follow.stop("Following failed: " + error.getMessage());
        }
    }

    private final class Events implements Follow.Listener {
        @Override
        public void onStarted(String name) {
            Log.i(TAG, "following started");
            sounds.play(Effect.ENGAGE);
            status.addEvent(Words.of(R.string.event_following, name));
        }

        @Override
        public void onEnded(String reason) {
            // Also in the system log: the activity log on screen only exists while someone is in control.
            Log.i(TAG, "following ended: " + reason);
            sounds.play(Effect.DISENGAGE);
            status.addEvent(Words.of(R.string.event_stopped_following, reason));
            Runnable work = afterwards;
            afterwards = () -> {
            };
            // Not here: the caller may hold the lock of the recognition view.
            ticker.execute(work);
        }
    }
}
