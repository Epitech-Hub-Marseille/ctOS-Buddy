package com.ctos.buddy.link.people;

/**
 * Whether the live recognition view runs, and when it has to end. It is started at the robot or by an
 * operator watching the camera, and never runs for longer than LIMIT_MS.
 */
public final class RecognitionMode {
    public static final long LIMIT_MS = 10 * 60_000;

    public interface Listener {
        /** @param operator who started it from the console, null when started on the robot */
        void onStarted(String operator);

        void onStopped(String reason);
    }

    private final Listener listener;
    private boolean isActive;
    private boolean isFromConsole;
    private long startedAt;

    public RecognitionMode(Listener listener) {
        this.listener = listener;
    }

    /** Does nothing while it already runs. */
    public synchronized void start(String operator, long now) {
        if (isActive) {
            return;
        }
        isActive = true;
        isFromConsole = operator != null;
        startedAt = now;
        listener.onStarted(operator);
    }

    public synchronized void stop(String reason) {
        if (isActive) {
            isActive = false;
            listener.onStopped(reason);
        }
    }

    /** The last watcher left the camera. A view started on the robot does not depend on them. */
    public synchronized void onVideoStopped() {
        if (isFromConsole) {
            stop("Nobody watches the camera any more");
        }
    }

    public synchronized void tick(long now) {
        if (isActive && now - startedAt >= LIMIT_MS) {
            stop("Time limit reached");
        }
    }

    public synchronized boolean isActive() {
        return isActive;
    }
}
