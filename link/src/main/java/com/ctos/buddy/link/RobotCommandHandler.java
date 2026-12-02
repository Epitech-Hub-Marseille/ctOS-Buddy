package com.ctos.buddy.link;

import java.util.function.Supplier;

/**
 * Turns console commands into robot calls. The server validates against the capability report,
 * the limits are checked again here because this is the last stop before the motors.
 */
public final class RobotCommandHandler implements CommandHandler {
    private static final String ROBOT_NOT_READY = "Robot is not ready, the Buddy app is paused or still starting";
    private static final int MAX_SPEECH_CHARS = 300;

    private final DriveSafety driveSafety;
    private final Supplier<RobotActions> robotSource;

    /** @param robotSource returns the robot, or null while it is not available (app paused, SDK not ready) */
    public RobotCommandHandler(DriveSafety driveSafety, Supplier<RobotActions> robotSource) {
        this.driveSafety = driveSafety;
        this.robotSource = robotSource;
    }

    @Override
    public void onCommand(CommandRequest command, Completion completion) {
        RobotActions robot = robotSource.get();
        if (robot == null) {
            if (command.direct) {
                return;
            }
            completion.fail(ROBOT_NOT_READY);
            return;
        }
        switch (command.action) {
            case ActionDefinitions.SPEAK:
                speak(robot, command, completion);
                break;
            case ActionDefinitions.SET_MOOD:
                robot.setMood(command.text("mood", ""), completion);
                break;
            case ActionDefinitions.MOVE_TO:
                moveTo(robot, command, completion);
                break;
            case ActionDefinitions.DRIVE:
                double[] speeds = driveSafety.onDrive(
                        command.number("linear", 0), command.number("angular", 0), System.currentTimeMillis());
                robot.drive(speeds[0], speeds[1]);
                break;
            default:
                completion.fail("Unknown action: " + command.action);
        }
    }

    private void speak(RobotActions robot, CommandRequest command, Completion completion) {
        String text = command.text("text", "").trim();
        if (text.isEmpty() || text.length() > MAX_SPEECH_CHARS) {
            completion.fail("text must be 1 to " + MAX_SPEECH_CHARS + " characters");
            return;
        }
        robot.speak(text, completion);
    }

    private void moveTo(RobotActions robot, CommandRequest command, Completion completion) {
        double forward = command.number("forwardM", 0);
        double turn = command.number("turnDeg", 0);
        if (Math.abs(forward) > ActionDefinitions.MAX_MOVE_METERS || Math.abs(turn) > ActionDefinitions.MAX_TURN_DEGREES) {
            completion.fail("move_to is limited to " + ActionDefinitions.MAX_MOVE_METERS + " m and "
                    + ActionDefinitions.MAX_TURN_DEGREES + " degrees");
            return;
        }
        robot.moveBy(forward, turn, completion);
    }
}
