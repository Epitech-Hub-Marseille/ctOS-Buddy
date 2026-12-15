package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ctos.buddy.link.nav.NavigationCommands;
import com.ctos.buddy.link.nav.Pose;
import com.ctos.buddy.link.nav.PoseEstimator;
import com.ctos.buddy.link.nav.RouteFollower;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class NavigationTest {
    private final FakeRobot robot = new FakeRobot();
    private final AutoPark park = Handlers.park(robot, new AutoParkTest.FakeSettings());
    private final PoseEstimator pose = new PoseEstimator();
    private final List<String> hazards = new ArrayList<>();
    private volatile String hazard;
    private final RouteFollower route = new RouteFollower(pose, () -> robot, new RouteFollower.Hazards() {
        @Override
        public String begin() {
            hazards.add("begin");
            return hazard;
        }

        @Override
        public String stopReason() {
            return hazard;
        }
    });
    private volatile boolean isFollowing;
    private long now = 10_000;
    private final CommandHandler others =
            new RobotCommandHandler(new DriveSafety(), new DriveSafety(), new CameraZoom(), park, () -> robot);
    private final NavigationCommands handler = new NavigationCommands(others, pose, route, park, () -> isFollowing, () -> now);
    private final List<String> outcomes = new ArrayList<>();
    private final CommandHandler.Completion completion = new CommandHandler.Completion() {
        @Override
        public void succeed() {
            outcomes.add("ok");
        }

        @Override
        public void fail(String message) {
            outcomes.add("fail: " + message);
        }
    };

    private void send(String action, String params, boolean isDirect) throws Exception {
        JsonObject json = JsonParser.parseString(params).getAsJsonObject();
        handler.onCommand(new CommandRequest("c" + outcomes.size(), action, json, isDirect), completion);
    }

    private void standAt(double x, double y, double heading) throws Exception {
        send("set_pose", "{\"level\":\"G\",\"x\":" + x + ",\"y\":" + y + ",\"headingDeg\":" + heading + "}", false);
        outcomes.clear();
    }

    private String reading(String name) {
        JsonObject metrics = new JsonObject();
        route.addReadings(metrics);
        pose.addReadings(metrics);
        return metrics.has(name) ? metrics.get(name).getAsString() : null;
    }

    private void waitUntilNot(String state) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (state.equals(reading("route")) && System.nanoTime() < end) {
            Thread.sleep(5);
        }
    }

    // ------------------------------------------------------------ the pose

    @Test
    void a_robot_that_was_never_told_where_it_is_reports_it_does_not_know() {
        assertEquals("unknown", reading("poseSource"));
        assertNull(reading("poseX"));
    }

    @Test
    void a_fix_sets_the_position_and_it_is_reported() throws Exception {
        standAt(3, 4, 90);
        assertEquals("G", reading("poseLevel"));
        assertEquals("3.0", reading("poseX"));
        assertEquals("90", reading("poseHeadingDeg"));
        assertEquals("1.0", reading("poseConfidence"));
        assertEquals("operator", reading("poseSource"));
    }

    @Test
    void a_move_turns_first_and_then_drives_straight_and_costs_confidence() throws Exception {
        standAt(0, 0, 0);
        send("move_to", "{\"forwardM\":2,\"turnDeg\":90}", false);
        Pose now = pose.current();
        assertEquals(0, now.x, 1e-9);
        assertEquals(2, now.y, 1e-9);
        assertEquals(90, now.headingDegrees, 1e-9);
        assertEquals("dead_reckoning", now.source);
        assertTrue(now.confidence < 1 && now.confidence > 0.9);
    }

    @Test
    void a_move_that_failed_adds_doubt_but_does_not_move_the_pose() throws Exception {
        standAt(0, 0, 0);
        robot.failNextWith = "blocked";
        send("move_to", "{\"forwardM\":2,\"turnDeg\":0}", false);
        assertEquals(0, pose.current().x, 1e-9);
        assertTrue(pose.current().confidence < 1);
        assertEquals("fail: blocked", outcomes.get(0));
    }

    @Test
    void live_driving_is_counted_for_as_long_as_the_commands_come() {
        pose.fix("G", 0, 0, 0, PoseEstimator.OPERATOR, 1);
        pose.onDrive(0.4, 0, 1_000);
        pose.onDrive(0.4, 0, 1_500);
        pose.onStopped(2_000);
        assertEquals(0.4, pose.current().x, 1e-9);
    }

    @Test
    void a_drive_stream_that_ends_is_counted_for_600_ms_only() {
        pose.fix("G", 0, 0, 0, PoseEstimator.OPERATOR, 1);
        pose.onDrive(0.5, 0, 1_000);
        pose.tick(9_000);
        assertEquals(0.3, pose.current().x, 1e-9);
    }

    @Test
    void charging_puts_the_robot_on_the_station() throws Exception {
        send("set_dock_pose", "{\"level\":\"G\",\"x\":10,\"y\":5,\"headingDeg\":180}", false);
        assertEquals("unknown", reading("poseSource"));
        pose.onCharging(true);
        assertEquals("10.0", reading("poseX"));
        assertEquals("dock", reading("poseSource"));
    }

    @Test
    void turning_to_face_a_point_is_the_shortest_way_round() {
        // Facing 170 degrees, a point at 190 degrees is 20 counter-clockwise, not 340 clockwise.
        assertEquals(20, new Pose("G", 0, 0, 170, 1, "dock").turnToFace(Math.cos(Math.toRadians(190)), Math.sin(Math.toRadians(190))), 1e-9);
        assertEquals(-90, new Pose("G", 0, 0, 0, 1, "dock").turnToFace(0, -3), 1e-9);
        assertEquals(180, Math.abs(new Pose("G", 0, 0, 0, 1, "dock").turnToFace(-3, 0)), 1e-9);
    }

    // ------------------------------------------------------------ the route

    @Test
    void a_route_is_refused_while_the_robot_does_not_know_where_it_is() throws Exception {
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"1,0\"}", false);
        assertTrue(outcomes.get(0).startsWith("fail: The robot does not know where it is"));
        assertTrue(robot.calls.isEmpty());
    }

    @Test
    void a_route_is_refused_when_the_position_is_too_uncertain() throws Exception {
        pose.fix("G", 0, 0, 0, PoseEstimator.OPERATOR, 0.2);
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"1,0\"}", false);
        assertTrue(outcomes.get(0).startsWith("fail"));
    }

    @Test
    void a_route_is_refused_on_another_level_and_for_long_or_broken_legs() throws Exception {
        standAt(0, 0, 0);
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"L1\",\"waypoints\":\"1,0\"}", false);
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"25,0\"}", false);
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"a,b\"}", false);
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"\"}", false);
        assertEquals("fail: The route is on level L1, the robot is on G", outcomes.get(0));
        assertEquals("fail: A leg of the route is longer than 20 m", outcomes.get(1));
        assertTrue(outcomes.get(2).startsWith("fail: waypoints must be"));
        assertTrue(outcomes.get(3).startsWith("fail: waypoints must be"));
        assertTrue(robot.calls.isEmpty());
    }

    @Test
    void a_route_is_refused_when_the_floor_cannot_be_trusted() throws Exception {
        standAt(0, 0, 0);
        hazard = "The robot cannot read the floor sensors";
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"1,0\"}", false);
        assertEquals("fail: The robot cannot read the floor sensors", outcomes.get(0));
    }

    @Test
    void a_route_is_refused_while_returning_to_base_or_following_somebody() throws Exception {
        standAt(0, 0, 0);
        isFollowing = true;
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"1,0\"}", false);
        assertEquals("fail: The robot is following somebody, stop it first", outcomes.get(0));
    }

    @Test
    void a_route_turns_to_each_point_and_ends_at_the_last_with_the_pose_there() throws Exception {
        standAt(0, 0, 0);
        send("follow_route", "{\"routeId\":\"r1\",\"level\":\"G\",\"waypoints\":\"3,0;3,2\"}", false);
        assertEquals("ok", outcomes.get(0));
        waitUntilNot("driving");
        assertEquals("arrived", reading("route"));
        assertEquals("r1", reading("routeId"));
        assertEquals(List.of("move:3.0,0.0", "move:2.0,90.0"), robot.calls);
        Pose end = pose.current();
        assertEquals(3, end.x, 1e-9);
        assertEquals(2, end.y, 1e-9);
        assertEquals(90, end.headingDegrees, 1e-9);
    }

    @Test
    void a_long_leg_is_driven_in_pieces_of_4_m() throws Exception {
        standAt(0, 0, 0);
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"10,0\"}", false);
        waitUntilNot("driving");
        assertEquals(List.of("move:4.0,0.0", "move:4.0,0.0", "move:2.0,0.0"), robot.calls);
    }

    @Test
    void a_failed_leg_ends_the_route_with_the_reason_and_stops_the_wheels() throws Exception {
        standAt(0, 0, 0);
        robot.failNextWith = "wheel blocked";
        send("follow_route", "{\"routeId\":\"r\",\"level\":\"G\",\"waypoints\":\"3,0\"}", false);
        waitUntilNot("driving");
        assertEquals("failed", reading("route"));
        assertEquals("wheel blocked", reading("routeNote"));
        assertTrue(robot.saw("stop"));
        assertTrue(pose.current().confidence < 1);
    }

    @Test
    void a_hazard_between_legs_stops_the_route() throws Exception {
        standAt(0, 0, 0);
        hazard = null;
        // The first leg is fine, the floor changes before the second.
        RouteFollower watching = new RouteFollower(pose, () -> robot, new RouteFollower.Hazards() {
            private int looks;

            @Override
            public String begin() {
                return null;
            }

            @Override
            public String stopReason() {
                return ++looks > 1 ? "Floor sensor alarm" : null;
            }
        });
        assertNull(watching.start("r", "G", "10,0"));
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        JsonObject metrics = new JsonObject();
        do {
            metrics = new JsonObject();
            watching.addReadings(metrics);
        } while ("driving".equals(metrics.get("route").getAsString()) && System.nanoTime() < end);
        assertEquals("failed", metrics.get("route").getAsString());
        assertEquals("Floor sensor alarm", metrics.get("routeNote").getAsString());
        assertEquals(List.of("move:4.0,0.0", "stop"), robot.calls);
    }

    @Test
    void stop_ends_a_route_and_other_driving_orders_do_too() throws Exception {
        for (String ender : new String[]{"stop", "drive", "move_to"}) {
            robot.calls.clear();
            pose.fix("G", 0, 0, 0, PoseEstimator.OPERATOR, 1);
            robot.isStalling = true;
            RouteFollower stalled = new RouteFollower(pose, () -> robot, new RouteFollower.Hazards() {
                @Override
                public String begin() {
                    return null;
                }

                @Override
                public String stopReason() {
                    return null;
                }
            });
            NavigationCommands commands = new NavigationCommands(others, pose, stalled, park, () -> false, () -> now);
            assertNull(stalled.start("r", "G", "5,0"));
            assertTrue(stalled.isActive());
            String params = ender.equals("drive") ? "{\"linear\":0.1,\"angular\":0}" : ender.equals("move_to") ? "{\"forwardM\":0.1,\"turnDeg\":0}" : "{}";
            commands.onCommand(new CommandRequest("x", ender, JsonParser.parseString(params).getAsJsonObject(), ender.equals("drive")), completion);
            assertFalse(stalled.isActive(), ender);
            JsonObject metrics = new JsonObject();
            stalled.addReadings(metrics);
            assertEquals("stopped", metrics.get("route").getAsString(), ender);
            robot.isStalling = false;
        }
    }

    @Test
    void the_station_position_and_fixes_are_validated() throws Exception {
        send("set_pose", "{\"level\":\"\",\"x\":1,\"y\":1,\"headingDeg\":0}", false);
        send("set_pose", "{\"level\":\"G\",\"x\":99999,\"y\":1,\"headingDeg\":0}", false);
        assertTrue(outcomes.get(0).startsWith("fail"));
        assertTrue(outcomes.get(1).startsWith("fail"));
        assertEquals("unknown", reading("poseSource"));
    }
}
