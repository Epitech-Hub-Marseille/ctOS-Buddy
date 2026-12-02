package com.ctos.buddy.link;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * The activity shown on the robot screen. It only records while someone controls the robot from the
 * console, and is emptied when control ends: outside a takeover there is nothing to show.
 */
public final class ControlActivityLog {
    /** What fits in the terminal window of the screen. */
    static final int MAX_LINES = 16;
    /** Live control arrives about ten times a second, one line per burst is enough. */
    static final long LIVE_CONTROL_BURST_GAP_MS = 2_000;

    private final LongSupplier clock;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.US);
    private final List<String> lines = new ArrayList<>();
    private ControllerInfo session = ControllerInfo.none();
    private String liveAction = "";
    private long liveActionSeenAt;

    public ControlActivityLog(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized void onController(ControllerInfo controller) {
        if (!controller.active) {
            session = ControllerInfo.none();
            lines.clear();
            liveAction = "";
            return;
        }
        boolean isSameController = session.active && session.userName.equals(controller.userName)
                && session.role.equals(controller.role);
        session = controller;
        if (!isSameController) {
            add(" !! ", "Control taken by " + controller.userName + " (" + controller.role + ")");
        }
    }

    public synchronized void commandReceived(String action, boolean isLiveControl) {
        if (!isLiveControl) {
            add(" .. ", "Order " + action + " received");
            return;
        }
        long now = clock.getAsLong();
        boolean isSameBurst = action.equals(liveAction) && now - liveActionSeenAt < LIVE_CONTROL_BURST_GAP_MS;
        liveAction = action;
        liveActionSeenAt = now;
        if (!isSameBurst) {
            add(" !! ", "Live control: " + action);
        }
    }

    public synchronized void commandSucceeded(String action) {
        add(" OK ", "Order " + action + " done");
    }

    public synchronized void commandFailed(String action, String message) {
        add("FAIL", "Command " + action + ": " + message);
    }

    /** Something the robot did on its own, such as turning the camera on. */
    public synchronized void event(String text) {
        add(" -- ", text);
    }

    /** Oldest first, like a terminal. */
    public synchronized List<String> lines() {
        return new ArrayList<>(lines);
    }

    private void add(String tag, String text) {
        if (!session.active) {
            return;
        }
        lines.add(timeFormat.format(new Date(clock.getAsLong())) + " [" + tag + "] " + text);
        if (lines.size() > MAX_LINES) {
            lines.remove(0);
        }
    }
}
