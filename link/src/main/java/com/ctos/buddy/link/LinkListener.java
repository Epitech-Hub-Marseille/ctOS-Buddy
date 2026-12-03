package com.ctos.buddy.link;

/** Link events for the UI and the robot. Callbacks arrive on link threads, not the Android main thread. */
public interface LinkListener {
    enum State { CONNECTING, READY, CLOSED }

    void onStateChange(State state, String detail);

    /** The server announces who controls the robot, or that nobody does. */
    void onController(ControllerInfo controller);

    /** A command arrived. Live control arrives many times a second. */
    void onCommandReceived(String action, boolean isLiveControl);

    /** An order finished successfully. */
    void onCommandSucceeded(String action);

    /** A command failed on the robot. Shown in the activity log of the screen. */
    void onCommandError(String action, String message);

    /** The operator sent a JPEG for the screen, or null to remove it. */
    void onScreenImage(byte[] jpeg);

    /** Someone is watching in the console: stream video. Repeated when another watcher joins. */
    void onVideoStart(int framesPerSecond);

    /** Nobody is watching any more, or the link dropped. */
    void onVideoStop();
}
