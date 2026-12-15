package com.ctos.buddy.link.nav;

import com.ctos.buddy.link.CommandHandler;
import com.ctos.buddy.link.RobotActions;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Drives a route the server planned: a list of points on one level, one after the other. It turns to face the
 * next point and drives to it in legs of at most 4 m, which BuddyOS does in a closed loop, and keeps the pose
 * estimator told. It stops when told to, when something it was told to watch for happens, and at the first leg
 * that fails. It has no obstacle sensing beyond that (decision 0025).
 */
public final class RouteFollower {
    public static final int MAX_POINTS = 40;
    public static final double MAX_SEGMENT_METERS = 20;
    static final double CHUNK_METERS = 4;
    static final double SKIP_BELOW_METERS = 0.10;
    static final double SKIP_TURN_BELOW_DEGREES = 2;
    static final long LEG_BASE_TIMEOUT_MS = 20_000;
    static final long LEG_TIMEOUT_MS_PER_METER = 10_000;

    /** Something that must end the route, such as a drop in front of the wheels. */
    public interface Hazards {
        /** Called when a route starts. Returns why none may start, or null, and takes what is seen now as normal. */
        String begin();

        /** Why the robot has to stop, or null. */
        String stopReason();
    }

    private final PoseEstimator pose;
    private final Supplier<RobotActions> robotSource;
    private final Hazards hazards;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "route-follower");
        thread.setDaemon(true);
        return thread;
    });

    private String state = "idle";
    private String routeId = "";
    private String note = "";
    private int run;
    private CountDownLatch waiting;

    public RouteFollower(PoseEstimator pose, Supplier<RobotActions> robotSource, Hazards hazards) {
        this.pose = pose;
        this.robotSource = robotSource;
        this.hazards = hazards;
    }

    public synchronized boolean isActive() {
        return "driving".equals(state);
    }

    /**
     * Starts the route. Returns why it cannot, or null when it started. A route is one list of points on the level
     * the robot is on, given as "x,y;x,y".
     */
    public synchronized String start(String id, String level, String waypoints) {
        if (isActive()) {
            return "The robot is already driving a route";
        }
        Pose here = pose.current();
        if (!here.isKnown() || here.confidence < PoseEstimator.MIN_CONFIDENCE_TO_DRIVE) {
            return "The robot does not know where it is well enough, say where it stands first";
        }
        if (!here.level.equals(level)) {
            return "The route is on level " + level + ", the robot is on " + here.level;
        }
        List<double[]> points = parse(waypoints);
        if (points == null) {
            return "waypoints must be 1 to " + MAX_POINTS + " points written x,y separated by ;";
        }
        double fromX = here.x;
        double fromY = here.y;
        for (double[] point : points) {
            if (Math.hypot(point[0] - fromX, point[1] - fromY) > MAX_SEGMENT_METERS) {
                return "A leg of the route is longer than " + (int) MAX_SEGMENT_METERS + " m";
            }
            fromX = point[0];
            fromY = point[1];
        }
        String refusal = hazards.begin();
        if (refusal != null) {
            return refusal;
        }
        RobotActions robot = robotSource.get();
        if (robot == null) {
            return "Robot is not ready, the Buddy app is paused or still starting";
        }
        state = "driving";
        routeId = id;
        note = "";
        int thisRun = ++run;
        worker.execute(() -> drive(robot, points, thisRun));
        return null;
    }

    /** Ends the route, and the leg in progress. The wheels are stopped by the caller. */
    public synchronized void cancel(String reason) {
        if (!isActive()) {
            return;
        }
        run++;
        state = "stopped";
        note = reason;
        if (waiting != null) {
            waiting.countDown();
        }
    }

    public synchronized void addReadings(JsonObject metrics) {
        metrics.addProperty("route", state);
        if (!routeId.isEmpty()) {
            metrics.addProperty("routeId", routeId);
        }
        if (!note.isEmpty()) {
            metrics.addProperty("routeNote", note);
        }
    }

    private void drive(RobotActions robot, List<double[]> points, int thisRun) {
        try {
            for (double[] point : points) {
                if (!goTo(robot, point[0], point[1], thisRun)) {
                    return;
                }
            }
            finish(thisRun, "arrived", "");
        } catch (RuntimeException error) {
            finish(thisRun, "failed", "Route failed: " + error.getMessage());
        }
    }

    /** Returns false when the route ended, with its state already set. */
    private boolean goTo(RobotActions robot, double x, double y, int thisRun) {
        Pose here = pose.current();
        double distance = here.distanceTo(x, y);
        if (distance < SKIP_BELOW_METERS) {
            return true;
        }
        double turn = here.turnToFace(x, y);
        double remaining = distance;
        boolean isFirst = true;
        while (remaining > SKIP_BELOW_METERS || (isFirst && Math.abs(turn) >= SKIP_TURN_BELOW_DEGREES)) {
            String stop = hazards.stopReason();
            if (stop != null) {
                robot.stopWheels();
                finish(thisRun, "failed", stop);
                return false;
            }
            double chunk = Math.min(CHUNK_METERS, remaining);
            double chunkTurn = isFirst && Math.abs(turn) >= SKIP_TURN_BELOW_DEGREES ? turn : 0;
            String failure = move(robot, chunk, chunkTurn, thisRun);
            if (failure != null) {
                robot.stopWheels();
                // How far the leg got is not known.
                pose.addDoubt(chunk);
                finish(thisRun, "failed", failure);
                return false;
            }
            pose.moved(chunk, chunkTurn);
            remaining -= chunk;
            isFirst = false;
        }
        return true;
    }

    private String move(RobotActions robot, double forward, double turn, int thisRun) {
        CountDownLatch done = new CountDownLatch(1);
        String[] outcome = new String[1];
        synchronized (this) {
            if (thisRun != run) {
                return "Stopped";
            }
            waiting = done;
        }
        robot.moveBy(forward, turn, new CommandHandler.Completion() {
            @Override
            public void succeed() {
                done.countDown();
            }

            @Override
            public void fail(String message) {
                outcome[0] = message;
                done.countDown();
            }
        });
        long timeout = LEG_BASE_TIMEOUT_MS + (long) (Math.abs(forward) * LEG_TIMEOUT_MS_PER_METER);
        try {
            if (!done.await(timeout, TimeUnit.MILLISECONDS)) {
                return "The robot did not finish a leg in time";
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "Interrupted";
        }
        return isCancelled(thisRun) ? "Stopped" : outcome[0];
    }

    private synchronized boolean isCancelled(int thisRun) {
        return thisRun != run;
    }

    /** A run that was cancelled has its state already, a late end of it changes nothing. */
    private synchronized void finish(int thisRun, String finalState, String finalNote) {
        if (thisRun == run) {
            state = finalState;
            note = finalNote;
        }
    }

    static List<double[]> parse(String waypoints) {
        if (waypoints == null || waypoints.trim().isEmpty()) {
            return null;
        }
        String[] parts = waypoints.split(";");
        if (parts.length > MAX_POINTS) {
            return null;
        }
        List<double[]> points = new ArrayList<>();
        for (String part : parts) {
            String[] pair = part.trim().split(",");
            if (pair.length != 2) {
                return null;
            }
            try {
                double x = Double.parseDouble(pair[0]);
                double y = Double.parseDouble(pair[1]);
                if (Double.isNaN(x) || Double.isNaN(y) || Double.isInfinite(x) || Double.isInfinite(y)) {
                    return null;
                }
                points.add(new double[]{x, y});
            } catch (NumberFormatException error) {
                return null;
            }
        }
        return points;
    }
}
