package com.ctos.buddy.link;

import com.ctos.buddy.link.sound.SoundMode;

/**
 * Handles the commands of the telephone, of face recognition, of following and of the robot's own
 * sounds, and passes every other command on.
 * They are apart from RobotCommandHandler because hanging up must work while the robot is not ready.
 */
public final class PeopleAndPhoneCommands implements CommandHandler {
    private static final String BUSY_RETURNING = "Robot is returning to base, the camera is in use until it is parked";

    /** What the app does for these commands. */
    public interface Features {
        void hangUp();

        /** Returns quickly and completes the order with the names of the people seen. */
        void identifyPeople(Completion completion);

        /** Completes the command once the view is asked for, or says why it cannot start. */
        void startRecognition(Completion completion);

        void stopRecognition(String reason);

        /** Returns why following cannot start, or null when it started. */
        String startFollowing(String personId, String session);

        /** The console supervising this run is still there. */
        void keepFollowing(String session);

        void stopFollowing(String reason);

        void setSounds(SoundMode mode);

        void setProfileStyle(boolean isProfiler);

        /** Cuts off what the robot is playing on its own account. */
        void silence();
    }

    private final CommandHandler others;
    private final AutoPark autoPark;
    private final Features features;

    public PeopleAndPhoneCommands(CommandHandler others, AutoPark autoPark, Features features) {
        this.others = others;
        this.autoPark = autoPark;
        this.features = features;
    }

    @Override
    public void onCommand(CommandRequest command, Completion completion) throws Exception {
        switch (command.action) {
            case ActionDefinitions.HANG_UP:
                features.hangUp();
                completion.succeed();
                break;
            case ActionDefinitions.IDENTIFY_PEOPLE:
                if (autoPark.isActive()) {
                    completion.fail(BUSY_RETURNING);
                } else {
                    features.identifyPeople(completion);
                }
                break;
            case ActionDefinitions.RECOGNITION_VIEW:
                setRecognitionView(command, completion);
                break;
            case ActionDefinitions.FOLLOW_PERSON:
                startFollowing(command, completion);
                break;
            case ActionDefinitions.FOLLOW:
                superviseFollowing(command, completion);
                break;
            case ActionDefinitions.DRIVE:
            case ActionDefinitions.MOVE_TO:
            case ActionDefinitions.MOVE_HEAD:
            case ActionDefinitions.RETURN_TO_BASE:
                features.stopFollowing("The operator moved the robot");
                others.onCommand(command, completion);
                break;
            case ActionDefinitions.HEAD:
                // Tilting keeps the face in view. Turning the head would point the camera away from the wheels.
                if (command.number("yawSpeed", 0) != 0) {
                    features.stopFollowing("The operator turned the head");
                }
                others.onCommand(command, completion);
                break;
            case ActionDefinitions.SET_SOUNDS:
                setSounds(command, completion);
                break;
            case ActionDefinitions.SET_PROFILE_STYLE:
                setProfileStyle(command, completion);
                break;
            case ActionDefinitions.STOP:
                features.silence();
                features.stopFollowing("Stopped by the operator");
                features.stopRecognition("Stopped by the operator");
                features.hangUp();
                others.onCommand(command, completion);
                break;
            default:
                others.onCommand(command, completion);
        }
    }

    private void setSounds(CommandRequest command, Completion completion) {
        SoundMode mode = SoundMode.of(command.text("mode", ""));
        if (mode == null) {
            completion.fail("mode must be all, effects or off");
            return;
        }
        features.setSounds(mode);
        completion.succeed();
    }

    private void setProfileStyle(CommandRequest command, Completion completion) {
        String style = command.text("style", "");
        if (!ActionDefinitions.CARD.equals(style) && !ActionDefinitions.PROFILER.equals(style)) {
            completion.fail("style must be card or profiler");
            return;
        }
        features.setProfileStyle(ActionDefinitions.PROFILER.equals(style));
        completion.succeed();
    }

    private void startFollowing(CommandRequest command, Completion completion) {
        String personId = command.text("personId", "");
        String session = command.text("session", "");
        if (personId.isEmpty() || session.isEmpty()) {
            completion.fail("personId and session are needed");
            return;
        }
        String refusal = autoPark.isActive() ? BUSY_RETURNING : features.startFollowing(personId, session);
        if (refusal != null) {
            completion.fail(refusal);
        } else {
            completion.succeed();
        }
    }

    private void superviseFollowing(CommandRequest command, Completion completion) {
        String mode = command.text("mode", "");
        if (ActionDefinitions.KEEP.equals(mode)) {
            features.keepFollowing(command.text("session", ""));
        } else if (ActionDefinitions.OFF.equals(mode)) {
            features.stopFollowing("Stopped by the operator");
        } else {
            completion.fail("mode must be keep or off");
            return;
        }
        completion.succeed();
    }

    private void setRecognitionView(CommandRequest command, Completion completion) {
        String mode = command.text("mode", "");
        if (ActionDefinitions.OFF.equals(mode)) {
            features.stopRecognition("Switched off by the operator");
            completion.succeed();
        } else if (!ActionDefinitions.ON.equals(mode)) {
            completion.fail("mode must be on or off");
        } else if (autoPark.isActive()) {
            completion.fail(BUSY_RETURNING);
        } else {
            features.startRecognition(completion);
        }
    }
}
