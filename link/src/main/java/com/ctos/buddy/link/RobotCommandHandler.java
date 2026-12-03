package com.ctos.buddy.link;

import java.util.function.Supplier;

/**
 * Turns console commands into robot calls. The server validates against the capability report,
 * the limits are checked again here because this is the last stop before the motors.
 */
public final class RobotCommandHandler implements CommandHandler {
    private static final String ROBOT_NOT_READY = "Robot is not ready, the Buddy app is paused or still starting";
    private static final String ROBOT_RETURNING = "Robot is returning to base, only stop is accepted until it is parked";
    private static final int MAX_SPEECH_CHARS = 300;

    private final DriveSafety wheelSafety;
    private final DriveSafety headSafety;
    private final CameraZoom zoom;
    private final AutoPark autoPark;
    private final Supplier<RobotActions> robotSource;

    /** @param robotSource returns the robot, or null while it is not available (app paused, SDK not ready) */
    public RobotCommandHandler(DriveSafety wheelSafety, DriveSafety headSafety, CameraZoom zoom, AutoPark autoPark,
                               Supplier<RobotActions> robotSource) {
        this.wheelSafety = wheelSafety;
        this.headSafety = headSafety;
        this.zoom = zoom;
        this.autoPark = autoPark;
        this.robotSource = robotSource;
    }

    @Override
    public void onCommand(CommandRequest command, Completion completion) {
        boolean isStop = command.action.equals(ActionDefinitions.STOP);
        // A robot driving itself home takes nothing but the order to stop.
        if (autoPark.isActive() && !isStop) {
            completion.fail(ROBOT_RETURNING);
            return;
        }
        if (isStop) {
            autoPark.cancel(System.currentTimeMillis());
        }
        if (command.action.equals(ActionDefinitions.ZOOM)) {
            zoom.set(command.number("level", CameraZoom.MIN_LEVEL)); // only the picture changes
            return;
        }
        if (command.action.equals(ActionDefinitions.SET_AUTOPARK)) {
            setAutoPark(command, completion);
            return;
        }
        RobotActions robot = robotSource.get();
        if (robot == null) {
            if (!command.direct) {
                completion.fail(ROBOT_NOT_READY);
            }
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
                double[] speeds = wheelSafety.onDrive(
                        command.number("linear", 0), command.number("angular", 0), System.currentTimeMillis());
                robot.drive(speeds[0], speeds[1]);
                break;
            case ActionDefinitions.HEAD:
                double[] headSpeeds = headSafety.onHead(
                        command.number("yawSpeed", 0), command.number("pitchSpeed", 0), System.currentTimeMillis());
                robot.driveHead(headSpeeds[0], headSpeeds[1]);
                break;
            case ActionDefinitions.MOVE_HEAD:
                moveHead(robot, command, completion);
                break;
            case ActionDefinitions.SET_LEDS:
                setLeds(robot, command, completion);
                break;
            case ActionDefinitions.LEDS_OFF:
                robot.ledsOff(completion);
                break;
            case ActionDefinitions.SET_VOLUME:
                setVolume(robot, command, completion);
                break;
            case ActionDefinitions.STOP:
                stopEverything(robot);
                break;
            case ActionDefinitions.RETURN_TO_BASE:
                returnToBase(completion);
                break;
            default:
                completion.fail("Unknown action: " + command.action);
        }
    }

    /** The order only starts the return, which takes longer than an order may. Telemetry follows it. */
    private void returnToBase(Completion completion) {
        String refusal = autoPark.request(System.currentTimeMillis());
        if (refusal != null) {
            completion.fail(refusal);
        } else {
            completion.succeed();
        }
    }

    private void setAutoPark(CommandRequest command, Completion completion) {
        String mode = command.text("mode", "");
        double percent = command.number("batteryPercent", -1);
        boolean isModeKnown = mode.equals(ActionDefinitions.ON) || mode.equals(ActionDefinitions.OFF);
        if (!isModeKnown || percent < AutoPark.MIN_THRESHOLD_PERCENT || percent > AutoPark.MAX_THRESHOLD_PERCENT) {
            completion.fail("mode must be on or off, batteryPercent " + AutoPark.MIN_THRESHOLD_PERCENT
                    + " to " + AutoPark.MAX_THRESHOLD_PERCENT);
            return;
        }
        autoPark.configure(mode.equals(ActionDefinitions.ON), (int) percent);
        completion.succeed();
    }

    private void stopEverything(RobotActions robot) {
        long now = System.currentTimeMillis();
        wheelSafety.onDrive(0, 0, now);
        headSafety.onHead(0, 0, now);
        robot.stopWheels();
        robot.stopHead();
        robot.stopSpeaking();
    }

    private void moveHead(RobotActions robot, CommandRequest command, Completion completion) {
        Double yaw = optionalNumber(command, "yawDeg");
        Double pitch = optionalNumber(command, "pitchDeg");
        if (yaw == null && pitch == null) {
            completion.fail("Give yawDeg, pitchDeg or both");
            return;
        }
        boolean isYawOutside = yaw != null && Math.abs(yaw) > ActionDefinitions.MAX_HEAD_YAW_DEG;
        boolean isPitchOutside = pitch != null
                && (pitch < ActionDefinitions.MIN_HEAD_PITCH_DEG || pitch > ActionDefinitions.MAX_HEAD_PITCH_DEG);
        if (isYawOutside || isPitchOutside) {
            completion.fail("The head turns " + ActionDefinitions.MAX_HEAD_YAW_DEG + " degrees to each side, "
                    + ActionDefinitions.MIN_HEAD_PITCH_DEG + " to " + ActionDefinitions.MAX_HEAD_PITCH_DEG + " up and down");
            return;
        }
        robot.moveHead(yaw, pitch, completion);
    }

    private static Double optionalNumber(CommandRequest command, String name) {
        return command.params.has(name) ? command.number(name, 0) : null;
    }

    private void setLeds(RobotActions robot, CommandRequest command, Completion completion) {
        LedRequest request;
        try {
            request = LedRequest.from(command);
        } catch (IllegalArgumentException error) {
            completion.fail(error.getMessage());
            return;
        }
        robot.setLeds(request, completion);
    }

    private void setVolume(RobotActions robot, CommandRequest command, Completion completion) {
        double percent = command.number("percent", -1);
        if (percent < 0 || percent > ActionDefinitions.MAX_VOLUME_PERCENT) {
            completion.fail("percent must be 0 to " + ActionDefinitions.MAX_VOLUME_PERCENT);
            return;
        }
        robot.setVolume((int) percent, completion);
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
