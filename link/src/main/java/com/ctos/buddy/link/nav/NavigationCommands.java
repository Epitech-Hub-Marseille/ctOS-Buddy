package com.ctos.buddy.link.nav;

import com.ctos.buddy.link.ActionDefinitions;
import com.ctos.buddy.link.AutoPark;
import com.ctos.buddy.link.CommandHandler;
import com.ctos.buddy.link.CommandRequest;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Handles the commands of the map (decision 0025 of ctos-api-contract) and keeps the position of the robot told
 * about every other order that moves it. It passes every command on after that. A route ends when anything else
 * moves the robot, since the route was planned from where it was.
 */
public final class NavigationCommands implements CommandHandler {
    private static final String BUSY_RETURNING = "Robot is returning to base, only stop is accepted until it is parked";
    private static final String BUSY_FOLLOWING = "The robot is following somebody, stop it first";

    private final CommandHandler others;
    private final PoseEstimator pose;
    private final RouteFollower route;
    private final AutoPark autoPark;
    private final BooleanSupplier isFollowing;
    private final LongSupplier clock;

    public NavigationCommands(CommandHandler others, PoseEstimator pose, RouteFollower route, AutoPark autoPark,
                              BooleanSupplier isFollowing, LongSupplier clock) {
        this.others = others;
        this.pose = pose;
        this.route = route;
        this.autoPark = autoPark;
        this.isFollowing = isFollowing;
        this.clock = clock;
    }

    @Override
    public void onCommand(CommandRequest command, Completion completion) throws Exception {
        switch (command.action) {
            case ActionDefinitions.FOLLOW_ROUTE:
                followRoute(command, completion);
                break;
            case ActionDefinitions.SET_POSE:
                setPose(command, completion, false);
                break;
            case ActionDefinitions.SET_DOCK_POSE:
                setPose(command, completion, true);
                break;
            case ActionDefinitions.STOP:
                route.cancel("Stopped by the operator");
                pose.onStopped(clock.getAsLong());
                others.onCommand(command, completion);
                break;
            case ActionDefinitions.DRIVE:
                if (!autoPark.isActive()) {
                    route.cancel("An operator drove the robot");
                    pose.onDrive(clamp(command.number("linear", 0), ActionDefinitions.MAX_LINEAR_SPEED),
                            clamp(command.number("angular", 0), ActionDefinitions.MAX_ANGULAR_SPEED), clock.getAsLong());
                }
                others.onCommand(command, completion);
                break;
            case ActionDefinitions.MOVE_TO:
                if (!autoPark.isActive()) {
                    route.cancel("An operator moved the robot");
                }
                others.onCommand(command, movedBy(command, completion));
                break;
            case ActionDefinitions.RETURN_TO_BASE:
            case ActionDefinitions.FOLLOW_PERSON:
                route.cancel("The robot was given another order that moves it");
                others.onCommand(command, completion);
                break;
            default:
                others.onCommand(command, completion);
        }
    }

    private void followRoute(CommandRequest command, Completion completion) {
        if (autoPark.isActive()) {
            completion.fail(BUSY_RETURNING);
            return;
        }
        if (isFollowing.getAsBoolean()) {
            completion.fail(BUSY_FOLLOWING);
            return;
        }
        String refusal = route.start(command.text("routeId", ""), command.text("level", ""), command.text("waypoints", ""));
        if (refusal != null) {
            completion.fail(refusal);
        } else {
            completion.succeed(); // the drive takes longer than an order may, telemetry tells how it goes
        }
    }

    private void setPose(CommandRequest command, Completion completion, boolean isDock) {
        String level = command.text("level", "");
        double x = command.number("x", Double.NaN);
        double y = command.number("y", Double.NaN);
        double heading = command.number("headingDeg", 0);
        boolean isUsable = !level.isEmpty() && Math.abs(x) <= ActionDefinitions.MAX_MAP_METERS
                && Math.abs(y) <= ActionDefinitions.MAX_MAP_METERS && !Double.isNaN(x) && !Double.isNaN(y);
        if (!isUsable) {
            completion.fail("level, x and y are needed, within " + (int) ActionDefinitions.MAX_MAP_METERS + " m");
            return;
        }
        if (isDock) {
            pose.setDock(level, x, y, heading);
        } else if (route.isActive()) {
            completion.fail("The robot is driving a route, stop it first");
            return;
        } else {
            pose.fix(level, x, y, heading, PoseEstimator.OPERATOR, 1);
        }
        completion.succeed();
    }

    private Completion movedBy(CommandRequest command, Completion completion) {
        double forward = command.number("forwardM", 0);
        double turn = command.number("turnDeg", 0);
        return new Completion() {
            @Override
            public void succeed() {
                pose.moved(forward, turn);
                completion.succeed();
            }

            @Override
            public void succeed(String message) {
                pose.moved(forward, turn);
                completion.succeed(message);
            }

            @Override
            public void fail(String message) {
                pose.addDoubt(Math.abs(forward));
                completion.fail(message);
            }
        };
    }

    private static double clamp(double value, double limit) {
        return Math.max(-limit, Math.min(limit, value));
    }
}
