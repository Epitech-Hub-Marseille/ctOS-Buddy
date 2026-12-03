package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ParkingCommandsTest {
    private final FakeRobot robot = new FakeRobot();
    private final AutoParkTest.FakeSettings settings = new AutoParkTest.FakeSettings();
    private final AutoPark park = Handlers.park(robot, settings);
    private final RobotCommandHandler handler =
            new RobotCommandHandler(new DriveSafety(), new DriveSafety(), new CameraZoom(), park, () -> robot);
    private final List<String> outcomes = new ArrayList<>();
    private final CommandHandler.Completion completion = new CommandHandler.Completion() {
        @Override
        public void succeed() {
            outcomes.add("ok");
        }

        @Override
        public void fail(String message) {
            outcomes.add("fail");
        }
    };

    @BeforeEach
    void start_returning() throws Exception {
        send("return_to_base", "{}", false);
    }

    @Test
    void return_to_base_answers_as_soon_as_the_robot_is_on_its_way() {
        assertEquals(List.of("ok"), outcomes);
        assertTrue(park.isActive());
    }

    @Test
    void takes_no_control_until_the_robot_is_parked() throws Exception {
        send("drive", "{\"linear\":0.2,\"angular\":0}", true);
        send("speak", "{\"text\":\"hello\"}", false);
        send("zoom", "{\"level\":2}", true);

        assertTrue(park.isActive());
        assertFalse(robot.saw("drive"));
        assertFalse(robot.saw("speak"));
        assertEquals("fail", outcomes.get(outcomes.size() - 1));
    }

    @Test
    void stop_ends_the_return_and_gives_control_back() throws Exception {
        send("stop", "{}", true);
        assertFalse(park.isActive());
        send("speak", "{\"text\":\"hello\"}", false);
        assertTrue(robot.saw("speak:hello"));
    }

    @Test
    void automatic_parking_can_be_set_from_the_console() throws Exception {
        send("stop", "{}", true);
        send("set_autopark", "{\"mode\":\"off\",\"batteryPercent\":35}", false);
        assertFalse(settings.isAutomatic());
        assertEquals(35, settings.thresholdPercent());

        send("set_autopark", "{\"mode\":\"on\",\"batteryPercent\":99}", false);
        assertEquals("fail", outcomes.get(outcomes.size() - 1));
        assertFalse(settings.isAutomatic());
    }

    private void send(String action, String params, boolean isDirect) throws Exception {
        JsonObject parsed = JsonParser.parseString(params).getAsJsonObject();
        handler.onCommand(new CommandRequest("c1", action, parsed, isDirect), completion);
    }
}
