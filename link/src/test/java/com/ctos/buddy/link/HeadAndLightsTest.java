package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class HeadAndLightsTest {
    private final FakeRobot robot = new FakeRobot();
    private final DriveSafety wheels = new DriveSafety();
    private final DriveSafety head = new DriveSafety();
    private final CameraZoom zoom = new CameraZoom();
    private final RobotCommandHandler handler = new RobotCommandHandler(wheels, head, zoom,
            Handlers.park(robot, new AutoParkTest.FakeSettings()), () -> robot);
    private final List<String> outcomes = new ArrayList<>();
    private final CommandHandler.Completion completion = new CommandHandler.Completion() {
        @Override
        public void succeed() {
            outcomes.add("ok");
        }

        @Override
        public void fail(String message) {
            outcomes.add("fail:" + message);
        }
    };

    private void send(String action, String json) throws Exception {
        JsonObject params = JsonParser.parseString(json).getAsJsonObject();
        handler.onCommand(new CommandRequest("c1", action, params, false), completion);
    }

    @Test
    void turns_the_head_and_leaves_an_axis_that_was_not_given() throws Exception {
        send("move_head", "{\"yawDeg\": -40}");

        assertTrue(robot.saw("headTo:-40.0,null"));
    }

    @Test
    void refuses_head_angles_beyond_the_mechanical_range() throws Exception {
        send("move_head", "{\"yawDeg\": 91}");
        send("move_head", "{\"pitchDeg\": -36}");
        send("move_head", "{}");

        assertFalse(robot.saw("headTo"));
        assertEquals(3, outcomes.size());
        assertTrue(outcomes.stream().allMatch(outcome -> outcome.startsWith("fail:")));
    }

    @Test
    void limits_live_head_speeds() throws Exception {
        send("head", "{\"yawSpeed\": 500, \"pitchSpeed\": -500}");

        assertTrue(robot.saw("head:60.0,-30.0"));
    }

    @Test
    void watchdog_stops_a_head_whose_stream_ended_and_leaves_still_wheels_alone() throws Exception {
        send("head", "{\"yawSpeed\": 20, \"pitchSpeed\": 0}");
        MotionWatchdog watchdog = new MotionWatchdog(wheels, head, () -> robot, line -> { });

        watchdog.check(System.currentTimeMillis() + DriveSafety.COMMAND_TIMEOUT_MS + 1);

        assertTrue(robot.saw("headStop"));
        assertFalse(robot.calls.contains("stop"));
    }

    @Test
    void stop_halts_wheels_head_and_speech() throws Exception {
        send("stop", "{}");

        assertTrue(robot.calls.contains("stop"));
        assertTrue(robot.calls.contains("headStop"));
        assertTrue(robot.calls.contains("hush"));
    }

    @Test
    void sends_leds_as_a_hex_colour() throws Exception {
        send("set_leds", "{\"target\": \"heart\", \"color\": \"red\", \"effect\": \"blink\", \"periodMs\": 400}");

        assertTrue(robot.saw("leds:heart,#FF0000,blink,400"));
    }

    @Test
    void refuses_to_fade_a_single_led() throws Exception {
        send("set_leds", "{\"target\": \"heart\", \"color\": \"red\", \"effect\": \"fade\"}");

        assertFalse(robot.saw("leds"));
        assertTrue(outcomes.get(0).contains("all LEDs"));
    }

    @Test
    void refuses_a_volume_outside_the_range() throws Exception {
        send("set_volume", "{\"percent\": 301}");

        assertFalse(robot.saw("volume"));
    }

    @Test
    void zoom_crops_the_centre_of_the_picture() throws Exception {
        send("zoom", "{\"level\": 2}");

        assertArrayEquals(new int[] {256, 192, 512, 384}, zoom.cropOf(1024, 768));
    }

    @Test
    void zoom_stays_within_its_range() throws Exception {
        send("zoom", "{\"level\": 99}");

        assertEquals(CameraZoom.MAX_LEVEL, zoom.level());
    }
}
