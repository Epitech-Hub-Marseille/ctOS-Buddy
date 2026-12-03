package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RobotCommandHandlerTest {
    private FakeRobot robot;
    private RobotCommandHandler handler;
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

    @BeforeEach
    void setUp() {
        robot = new FakeRobot();
        handler = handlerFor(() -> robot);
    }

    private static CommandRequest order(String action, String key, Object value) {
        JsonObject params = new JsonObject();
        if (value instanceof Number) {
            params.addProperty(key, (Number) value);
        } else if (value != null) {
            params.addProperty(key, value.toString());
        }
        return new CommandRequest("c1", action, params, false);
    }

    @Test
    void speak_reaches_the_robot_and_completes() throws Exception {
        handler.onCommand(order("speak", "text", "hello"), completion);

        assertTrue(robot.saw("speak:hello"));
        assertEquals("ok", outcomes.get(0));
    }

    @Test
    void speak_rejects_empty_and_oversized_text() throws Exception {
        handler.onCommand(order("speak", "text", "   "), completion);
        handler.onCommand(order("speak", "text", new String(new char[301]).replace('\0', 'x')), completion);

        assertFalse(robot.saw("speak"));
        assertEquals(2, outcomes.size());
        assertTrue(outcomes.get(0).startsWith("fail:"));
    }

    @Test
    void move_to_beyond_the_contract_limit_is_refused_before_the_motors() throws Exception {
        handler.onCommand(order("move_to", "forwardM", 50), completion);

        assertFalse(robot.saw("move"));
        assertTrue(outcomes.get(0).startsWith("fail:"));
    }

    @Test
    void drive_is_clamped_to_the_contract_range() throws Exception {
        JsonObject params = new JsonObject();
        params.addProperty("linear", 9);
        params.addProperty("angular", -9);

        handler.onCommand(new CommandRequest("c2", "drive", params, true), completion);

        assertTrue(robot.saw("drive:0.5,-1.0"));
    }

    @Test
    void orders_fail_with_a_clear_message_when_no_robot_is_available() throws Exception {
        RobotCommandHandler noRobot = handlerFor(() -> null);

        noRobot.onCommand(order("speak", "text", "hi"), completion);

        assertTrue(outcomes.get(0).contains("not ready"));
    }

    @Test
    void direct_commands_are_dropped_silently_when_no_robot_is_available() throws Exception {
        RobotCommandHandler noRobot = handlerFor(() -> null);

        noRobot.onCommand(new CommandRequest("c3", "drive", new JsonObject(), true), completion);

        assertTrue(outcomes.isEmpty());
    }

    @Test
    void unknown_actions_fail() throws Exception {
        handler.onCommand(order("self_destruct", "x", 1), completion);

        assertEquals("fail:Unknown action: self_destruct", outcomes.get(0));
    }

    @Test
    void watchdog_stops_the_robot_after_the_drive_stream_ends() throws Exception {
        DriveSafety wheels = new DriveSafety();
        DriveSafety head = new DriveSafety();
        RobotCommandHandler driving = new RobotCommandHandler(wheels, head, new CameraZoom(),
                Handlers.park(robot, new AutoParkTest.FakeSettings()), () -> robot);
        MotionWatchdog watchdog = new MotionWatchdog(wheels, head, () -> robot, line -> { });
        watchdog.start();
        try {
            driving.onCommand(live("drive", "linear", 0.3, "angular", 0), completion);

            long deadline = System.currentTimeMillis() + 2_000;
            while (!robot.saw("stop") && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }
        } finally {
            watchdog.stop();
        }

        assertTrue(robot.saw("stop"));
    }

    private static RobotCommandHandler handlerFor(Supplier<RobotActions> robot) {
        return new RobotCommandHandler(new DriveSafety(), new DriveSafety(), new CameraZoom(),
                Handlers.park(new FakeRobot(), new AutoParkTest.FakeSettings()), robot);
    }

    private static CommandRequest live(String action, String first, double firstValue, String second, double secondValue) {
        JsonObject params = new JsonObject();
        params.addProperty(first, firstValue);
        params.addProperty(second, secondValue);
        return new CommandRequest("d1", action, params, true);
    }
}
