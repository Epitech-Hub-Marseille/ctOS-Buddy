package com.ctos.buddy.link.follow;

import static com.ctos.buddy.link.follow.Scene.ADA;
import static com.ctos.buddy.link.follow.Scene.ADA_PERSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ctos.buddy.link.DriveSafety;
import com.ctos.buddy.link.people.PeopleRegistry;
import com.ctos.buddy.link.people.PeopleStore;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FollowTest {
    private static final String SESSION = "session-1";
    private static final long STEP_MS = 100;
    private static final long PICTURE_EVERY_MS = 500;

    private final FakeHardware robot = new FakeHardware();
    private final PeopleRegistry registry = new PeopleRegistry(new NoStore(), () -> 0);
    private final DriveSafety wheels = new DriveSafety();
    private final List<String> events = new ArrayList<>();
    private FakeHardware attached = robot;
    private long now = 1_000;
    private final Follow follow = new Follow(() -> attached, registry, wheels, new Follow.Listener() {
        @Override
        public void onStarted(String name) {
            events.add("started " + name);
        }

        @Override
        public void onEnded(String reason) {
            events.add(reason);
        }
    });

    FollowTest() {
        registry.replace(List.of(ADA_PERSON, Scene.BOB_PERSON));
    }

    private void start() {
        assertNull(follow.start(ADA, SESSION, now));
    }

    private void seeAda() {
        follow.observe(List.of(Scene.matched(Scene.FAR_FACE, ADA_PERSON)), List.of(Scene.BODY), now);
    }

    private void seeNobody() {
        follow.observe(List.of(), List.of(), now);
    }

    /** Time passes with the operator there, and the camera showing what look puts in front of it. */
    private void supervise(long duration, Runnable look) {
        for (long passed = 0; passed < duration; passed += STEP_MS) {
            now += STEP_MS;
            follow.keep(SESSION, now);
            if (passed % PICTURE_EVERY_MS == 0) {
                look.run();
            }
            follow.tick(now);
        }
    }

    private String ending() {
        return events.get(events.size() - 1);
    }

    @Test
    void drives_towards_a_person_further_than_the_kept_distance() {
        start();

        supervise(1_000, this::seeAda);

        assertTrue(robot.linear > 0, "linear " + robot.linear);
        assertEquals(0, robot.angular);
    }

    @Test
    void does_not_move_on_a_single_match_of_the_face() {
        start();
        seeAda();

        follow.tick(now);

        assertEquals(0, robot.linear);
    }

    @Test
    void ends_when_the_console_stops_supervising() {
        start();
        supervise(1_000, this::seeAda);

        now += Follow.SUPERVISION_TIMEOUT_MS + STEP_MS;
        follow.tick(now);

        assertFalse(follow.isActive());
        assertEquals("The operator is no longer supervising", ending());
        assertEquals(0, robot.linear);
    }

    @Test
    void a_late_message_of_the_console_does_not_start_it_again() {
        start();
        follow.stop("Stopped by the operator");

        follow.keep(SESSION, now);
        seeAda();
        follow.tick(now);

        assertFalse(follow.isActive());
    }

    @Test
    void a_message_of_another_session_does_not_keep_it_going() {
        start();

        now += Follow.SUPERVISION_TIMEOUT_MS;
        follow.keep("another", now);
        follow.tick(now + STEP_MS);

        assertFalse(follow.isActive());
    }

    @Test
    void ends_when_the_person_is_never_recognised() {
        start();

        supervise(Follow.ACQUIRE_MS + STEP_MS, this::seeNobody);

        assertEquals("Did not recognise Ada", ending());
    }

    @Test
    void stands_still_and_then_ends_when_the_person_is_lost() {
        start();
        supervise(1_000, this::seeAda);

        supervise(1_000, this::seeNobody);
        assertEquals(0, robot.linear);
        assertTrue(follow.isActive());

        supervise(Follow.LOST_MS, this::seeNobody);
        assertEquals("Lost sight of Ada", ending());
    }

    @Test
    void does_not_drive_on_an_old_picture() {
        start();
        supervise(1_000, this::seeAda);

        supervise(Follow.PICTURE_MAX_AGE_MS + 2 * STEP_MS, () -> { });

        assertEquals(0, robot.linear);
    }

    @Test
    void waits_in_front_of_something_close() {
        start();
        robot.surroundings = Scene.ahead(Follow.HOLD_DISTANCE_MM - 1);

        supervise(1_000, this::seeAda);

        assertEquals(0, robot.linear);
        assertTrue(follow.isActive());
    }

    @Test
    void ends_when_something_stays_in_the_way_of_a_person_further_off() {
        start();
        robot.surroundings = Scene.ahead(Follow.HOLD_DISTANCE_MM - 1);

        supervise(Follow.BLOCKED_MS + 2_000, this::seeAda);

        assertEquals("Something is in the way", ending());
    }

    @Test
    void ends_at_once_when_something_is_too_close() {
        start();
        supervise(1_000, this::seeAda);

        robot.surroundings = Scene.ahead(Follow.DANGER_DISTANCE_MM - 1);
        follow.tick(now);

        assertEquals("Something is too close in front, 34 cm", ending());
        assertEquals(1, robot.stops);
    }

    @Test
    void ends_when_a_floor_sensor_sees_something_else() {
        start();
        FloorReading[] floor = Scene.floor(100);
        floor[3] = new FloorReading(400, false, false);

        robot.surroundings = new Surroundings(new int[5], floor, false);
        follow.tick(now);

        assertEquals("The floor sensors see a change, there may be a drop", ending());
    }

    @Test
    void does_not_start_without_floor_readings() {
        robot.surroundings = new Surroundings(new int[5], Scene.floor(0), false);

        assertNotNull(follow.start(ADA, SESSION, now));
        assertFalse(follow.isActive());
    }

    @Test
    void ends_on_a_touch_on_the_head() {
        start();

        robot.surroundings = new Surroundings(new int[5], Scene.floor(100), true);
        follow.tick(now);

        assertEquals("Stopped by a touch on the head", ending());
    }

    @Test
    void does_not_start_while_charging_or_low() {
        robot.isCharging = true;
        assertNotNull(follow.start(ADA, SESSION, now));
        robot.isCharging = false;
        robot.battery = Follow.MIN_BATTERY_PERCENT - 1;
        assertNotNull(follow.start(ADA, SESSION, now));
    }

    @Test
    void ends_when_the_battery_runs_low() {
        start();

        robot.battery = Follow.MIN_BATTERY_PERCENT - 1;
        follow.tick(now);

        assertEquals("The battery is below 25 percent", ending());
    }

    @Test
    void ends_after_the_time_limit() {
        start();

        supervise(Follow.LIMIT_MS, this::seeAda);

        assertEquals("Time limit of 3 minutes reached", ending());
    }

    @Test
    void ends_when_the_person_is_deleted() {
        start();
        registry.replace(List.of());

        follow.tick(now);

        assertEquals("Ada is no longer enrolled", ending());
    }

    @Test
    void ends_when_the_app_leaves_the_screen() {
        start();
        attached = null;

        follow.tick(now);

        assertEquals("The app left the screen", ending());
    }

    @Test
    void follows_only_enrolled_people() {
        assertNotNull(follow.start("ppl-ffffffffffff", SESSION, now));
    }

    @Test
    void the_dead_man_timer_stops_the_wheels_when_the_ticks_stop() {
        start();
        supervise(1_000, this::seeAda);

        assertTrue(wheels.shouldStop(now + DriveSafety.COMMAND_TIMEOUT_MS));
    }

    private static final class NoStore implements PeopleStore {
        @Override
        public String load() {
            return null;
        }

        @Override
        public void save(String text) {
        }
    }
}
