package com.ctos.buddy.link.follow;

import com.ctos.buddy.link.DriveSafety;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;
import com.ctos.buddy.link.people.PeopleRegistry;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The robot following one enrolled person. A run asked for from the console lasts only while that
 * operator supervises. A run started on the robot screen has the people next to it for that. Both
 * end when the person is lost, when the floor under the
 * robot changes, on a touch on its head, when the battery runs low and after LIMIT_MS. It does not
 * stop for obstacles, see decision 0011. An ended run never starts again by
 * itself: late messages of the console are ignored.
 *
 * <p>Pure logic: the caller supplies the clock. observe() brings what the camera saw, tick() has to be
 * called about ten times a second and is the only place that makes the robot move. Every speed also
 * feeds the dead-man timer of live drive, so wheels stop if the ticks stop.
 */
public final class Follow {
    public static final long LIMIT_MS = 3 * 60_000;
    /** The console repeats that it is there twice a second. */
    public static final long SUPERVISION_TIMEOUT_MS = 2_000;
    /** Time to recognise the face after the start. */
    public static final long ACQUIRE_MS = 15_000;
    /** Time a person may stay unseen before following ends. */
    public static final long LOST_MS = 8_000;
    /** An older picture is not driven on. */
    static final long PICTURE_MAX_AGE_MS = 1_000;
    public static final int MIN_BATTERY_PERCENT = 25;
    private static final double HEAD_PITCH_DEGREES = 20;

    public interface Listener {
        void onStarted(String name);

        void onEnded(String reason);
    }

    private final Supplier<FollowHardware> hardwareSource;
    private final PeopleRegistry registry;
    private final DriveSafety wheels;
    private final Listener listener;
    private Run run;
    private String lastEnding = "";

    /** @param hardwareSource returns the robot, or null while it is not available */
    public Follow(Supplier<FollowHardware> hardwareSource, PeopleRegistry registry, DriveSafety wheels, Listener listener) {
        this.hardwareSource = hardwareSource;
        this.registry = registry;
        this.wheels = wheels;
        this.listener = listener;
    }

    /**
     * @param session chosen by the console, only messages carrying it keep this run going
     * @return why following cannot start, or null when it started
     */
    public synchronized String start(String personId, String session, long now) {
        return begin(personId, Objects.requireNonNull(session, "session"), now);
    }

    /**
     * Starts a run asked for on the robot screen, which no console has to supervise.
     *
     * @return why following cannot start, or null when it started
     */
    public synchronized String startOnRobot(String personId, long now) {
        return begin(personId, null, now);
    }

    private String begin(String personId, String session, long now) {
        if (run != null) {
            return "Already following " + run.name + ", stop that first";
        }
        FollowHardware hardware = hardwareSource.get();
        if (hardware == null) {
            return "Robot is not ready, the Buddy app is paused or still starting";
        }
        String name = registry.nameOf(personId);
        if (name == null) {
            return "This robot knows no enrolled person with that id";
        }
        String refusal = batteryRefusal(hardware);
        if (refusal != null) {
            return refusal;
        }
        Surroundings around = hardware.surroundings();
        if (around == null) {
            return "The sensors cannot be read";
        }
        FloorGuard floor = FloorGuard.startingOn(around.floor);
        if (floor == null) {
            return "The floor sensors give no reading, the robot could not notice a drop";
        }
        run = new Run(personId, name, session, floor, now);
        lastEnding = "";
        hardware.lookAhead(HEAD_PITCH_DEGREES);
        listener.onStarted(name);
        return null;
    }

    /** The console is still there. Anything but the running session is ignored. */
    public synchronized void keep(String session, long now) {
        if (run != null && run.isSupervised() && run.session.equals(session)) {
            run.supervisedAt = now;
        }
    }

    /** For endings that only concern the console: a run started on the robot goes on. */
    public synchronized void stopIfSupervised(String reason) {
        if (run != null && run.isSupervised()) {
            stop(reason);
        }
    }

    public synchronized void stop(String reason) {
        if (run == null) {
            return;
        }
        run = null;
        lastEnding = reason;
        wheels.onDrive(0, 0, 0);
        FollowHardware hardware = hardwareSource.get();
        if (hardware != null) {
            hardware.stopWheels();
        }
        listener.onEnded(reason);
    }

    /**
     * What the camera saw.
     *
     * @param takenAt when the picture was asked for
     */
    public synchronized void observe(List<FaceTag> faces, List<FaceBox> bodies, long takenAt) {
        if (run == null) {
            return;
        }
        double heading = run.turns.headingAt(takenAt);
        Target target = run.lock.find(faces, bodies, heading - run.pictureHeading, takenAt);
        run.pictureHeading = heading;
        run.target = target;
        if (target != null) {
            run.seenAt = takenAt;
            run.aim = target;
            run.aimHeading = heading;
        }
    }

    public synchronized void tick(long now) {
        if (run == null) {
            return;
        }
        FollowHardware hardware = hardwareSource.get();
        Surroundings around = hardware != null ? hardware.surroundings() : null;
        String ending = endingFor(hardware, around, now);
        if (ending != null) {
            stop(ending);
            return;
        }
        move(hardware, now);
    }

    public synchronized boolean isActive() {
        return run != null;
    }

    /** Who is being followed, or null. */
    public synchronized String followedName() {
        return run != null ? run.name : null;
    }

    /** The box of the followed person in the latest picture, or null. */
    public synchronized FaceBox targetBox() {
        return run != null && run.target != null ? run.target.box : null;
    }

    public synchronized void addReadings(JsonObject metrics) {
        if (run == null) {
            metrics.addProperty("follow", "off");
        } else {
            metrics.addProperty("follow", run.target != null ? "following" : "searching");
            metrics.addProperty("followPerson", run.name);
        }
        if (!lastEnding.isEmpty()) {
            metrics.addProperty("followEnded", lastEnding);
        }
    }

    private static String batteryRefusal(FollowHardware hardware) {
        if (hardware.isCharging()) {
            return "The robot is charging, take it off the station or cable first";
        }
        if (hardware.batteryPercent() < MIN_BATTERY_PERCENT) {
            return "The battery is below " + MIN_BATTERY_PERCENT + " percent";
        }
        return null;
    }

    /** Why the run has to end now, or null. */
    private String endingFor(FollowHardware hardware, Surroundings around, long now) {
        if (hardware == null) {
            return "The app left the screen";
        }
        if (run.isSupervised() && now - run.supervisedAt > SUPERVISION_TIMEOUT_MS) {
            return "The operator is no longer supervising";
        }
        if (now - run.startedAt >= LIMIT_MS) {
            return "Time limit of " + LIMIT_MS / 60_000 + " minutes reached";
        }
        if (registry.nameOf(run.personId) == null) {
            return run.name + " is no longer enrolled";
        }
        String battery = batteryRefusal(hardware);
        if (battery != null) {
            return battery;
        }
        String danger = dangerFor(around);
        return danger != null ? danger : lossFor(now);
    }

    private String dangerFor(Surroundings around) {
        if (around == null) {
            return "The sensors stopped answering";
        }
        if (around.isHeadTouched) {
            return "Stopped by a touch on the head";
        }
        return run.floor.isStillFloor(around.floor) ? null : "The floor sensors see a change, there may be a drop";
    }

    private String lossFor(long now) {
        if (run.seenAt == 0) {
            return now - run.startedAt >= ACQUIRE_MS ? "Did not recognise " + run.name : null;
        }
        return now - run.seenAt >= LOST_MS ? "Lost sight of " + run.name : null;
    }

    private void move(FollowHardware hardware, long now) {
        double seconds = Math.min(now - run.movedAt, DriveSafety.COMMAND_TIMEOUT_MS) / 1000.0;
        run.turns.add(now, Math.toDegrees(run.angular * seconds));
        double linear = 0;
        double angular = 0;
        if (run.aim != null && now - run.seenAt <= PICTURE_MAX_AGE_MS) {
            // The picture is older than this moment: what was turned since then is already done.
            double bearing = run.aim.bearingDegrees + run.turns.latest() - run.aimHeading;
            run.isPivoting = Steering.mustPivot(bearing, run.isPivoting);
            if (run.isPivoting) {
                angular = Steering.pivotAngular(bearing);
            } else {
                angular = Steering.angular(bearing);
                // A look that misses the person does not stop a turn towards them, only driving.
                linear = run.target != null ? Steering.linear(run.aim.distanceMeters) : 0;
            }
        }
        run.angular = angular;
        run.movedAt = now;
        double[] speeds = wheels.onFollow(linear, angular, now);
        hardware.driveFollowing(speeds[0], speeds[1]);
    }

    private static final class Run {
        private final String personId;
        private final String name;
        /** Null for a run started on the robot. */
        private final String session;
        private final FloorGuard floor;
        private final TargetLock lock;
        private final long startedAt;
        private long supervisedAt;
        private long seenAt;
        private long movedAt;
        private double angular;
        private final TurnLog turns;
        /** Which way the robot faced when the latest picture was taken, seen or not. */
        private double pictureHeading;
        /** Null when the latest picture does not show the person. */
        private Target target;
        /** Where the person was last seen, and which way the robot faced then. */
        private Target aim;
        private double aimHeading;
        private boolean isPivoting;

        Run(String personId, String name, String session, FloorGuard floor, long now) {
            this.personId = personId;
            this.name = name;
            this.session = session;
            this.floor = floor;
            this.lock = new TargetLock(personId);
            this.startedAt = now;
            this.supervisedAt = now;
            this.movedAt = now;
            this.turns = new TurnLog(now);
        }

        boolean isSupervised() {
            return session != null;
        }
    }
}
