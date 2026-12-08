package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ctos.buddy.link.sound.SoundMode;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PeopleAndPhoneCommandsTest {
    private final List<String> done = new ArrayList<>();
    private final AutoPark parking = Handlers.park(new FakeRobot(), new AutoParkTest.FakeSettings());
    private final PeopleAndPhoneCommands commands = new PeopleAndPhoneCommands(
            (command, completion) -> done.add("passed on " + command.action), parking, new PeopleAndPhoneCommands.Features() {
        @Override
        public void hangUp() {
            done.add("hung up");
        }

        @Override
        public void identifyPeople(CommandHandler.Completion completion) {
            done.add("identify");
        }

        @Override
        public void startRecognition(CommandHandler.Completion completion) {
            done.add("recognition on");
        }

        @Override
        public void stopRecognition(String reason) {
            done.add("recognition off");
        }

        @Override
        public String startFollowing(String personId, String session) {
            done.add("follow " + personId + " " + session);
            return null;
        }

        @Override
        public void keepFollowing(String session) {
            done.add("keep " + session);
        }

        @Override
        public void stopFollowing(String reason) {
            done.add("follow off");
        }

        @Override
        public void setSounds(SoundMode mode) {
            done.add("sounds " + mode.word);
        }

        @Override
        public void setProfileStyle(boolean isProfiler) {
            done.add("profiler " + isProfiler);
        }

        @Override
        public void silence() {
            done.add("silenced");
        }
    });
    private final CommandHandler.Completion completion = new CommandHandler.Completion() {
        @Override
        public void succeed() {
            done.add("ok");
        }

        @Override
        public void fail(String message) {
            done.add("failed");
        }
    };

    private void run(String action) throws Exception {
        commands.onCommand(new CommandRequest("c1", action, new JsonObject(), false), completion);
    }

    private void switchRecognition(String mode) throws Exception {
        JsonObject params = new JsonObject();
        params.addProperty("mode", mode);
        commands.onCommand(new CommandRequest("c2", ActionDefinitions.RECOGNITION_VIEW, params, true), completion);
    }

    @Test
    void changes_the_profile_style_and_refuses_an_unknown_one() throws Exception {
        send(ActionDefinitions.SET_PROFILE_STYLE, "style", ActionDefinitions.PROFILER);
        send(ActionDefinitions.SET_PROFILE_STYLE, "style", "poster");

        assertEquals(List.of("profiler true", "ok", "failed"), done);
    }

    @Test
    void stop_hangs_up_and_still_stops_the_rest() throws Exception {
        run(ActionDefinitions.STOP);

        assertEquals(List.of("silenced", "follow off", "recognition off", "hung up", "passed on stop"), done);
    }

    private void send(String action, String... namesAndValues) throws Exception {
        JsonObject params = new JsonObject();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            params.addProperty(namesAndValues[index], namesAndValues[index + 1]);
        }
        commands.onCommand(new CommandRequest("c3", action, params, false), completion);
    }

    @Test
    void sets_what_may_be_heard_and_refuses_other_words() throws Exception {
        send(ActionDefinitions.SET_SOUNDS, "mode", "effects");
        send(ActionDefinitions.SET_SOUNDS, "mode", "loud");

        assertEquals(List.of("sounds effects", "ok", "failed"), done);
    }

    @Test
    void starts_and_supervises_following() throws Exception {
        send(ActionDefinitions.FOLLOW_PERSON, "personId", "ppl-1", "session", "s1");
        send(ActionDefinitions.FOLLOW, "mode", ActionDefinitions.KEEP, "session", "s1");

        assertEquals(List.of("follow ppl-1 s1", "ok", "keep s1", "ok"), done);
    }

    @Test
    void ends_following_when_the_operator_moves_the_robot() throws Exception {
        run(ActionDefinitions.DRIVE);

        assertEquals(List.of("follow off", "passed on drive"), done);
    }

    @Test
    void goes_on_following_while_the_operator_only_tilts_the_head() throws Exception {
        send(ActionDefinitions.HEAD, "yawSpeed", "0", "pitchSpeed", "10");

        assertEquals(List.of("passed on head"), done);
    }

    @Test
    void switches_the_recognition_view_on_and_off() throws Exception {
        switchRecognition(ActionDefinitions.ON);
        switchRecognition(ActionDefinitions.OFF);

        assertEquals(List.of("recognition on", "recognition off", "ok"), done);
    }

    @Test
    void does_not_start_the_recognition_view_while_the_robot_returns_to_base() throws Exception {
        parking.request(System.currentTimeMillis());

        switchRecognition(ActionDefinitions.ON);

        assertEquals(List.of("failed"), done.subList(done.size() - 1, done.size()));
    }

    @Test
    void refuses_to_use_the_camera_while_the_robot_returns_to_base() throws Exception {
        parking.request(System.currentTimeMillis());

        run(ActionDefinitions.IDENTIFY_PEOPLE);

        assertTrue(done.contains("failed"), done.toString());
        assertTrue(!done.contains("identify"), done.toString());
    }
}
