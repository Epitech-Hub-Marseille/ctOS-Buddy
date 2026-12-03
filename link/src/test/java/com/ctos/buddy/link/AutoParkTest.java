package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutoParkTest {
    private static final long SECOND = 1_000;
    private static final long ANSWER_WAIT_MS = 2_000;

    private final FakeRobot robot = new FakeRobot();
    private final FakeSettings settings = new FakeSettings();
    private final List<String> events = new ArrayList<>();
    private Executor answers = Runnable::run;
    private final AutoPark park = new AutoPark(() -> robot, settings, new AutoPark.Listener() {
        @Override
        public void onParkingStarted() {
            events.add("started");
        }

        @Override
        public void onParkingEnded(String outcome) {
            events.add(outcome);
        }
    }, answer -> answers.execute(answer));
    private long now = 1_000_000;

    @BeforeEach
    void away_from_the_base() {
        robot.isCharging = false;
        robot.battery = 77;
    }

    @Test
    void starts_the_routine_only_after_the_camera_had_time_to_be_handed_back() {
        assertNull(park.request(now));
        run(2);
        assertFalse(robot.saw("dock"));
        run(2);
        assertTrue(robot.saw("dock:start"));
    }

    @Test
    void stops_the_routine_once_charging_so_it_does_not_drive_off_again() {
        park.request(now);
        run(10);
        robot.isCharging = true;
        run(7);
        assertTrue(robot.saw("dock:stop"));
        run(11);
        assertEquals("parked", state());
        assertEquals(List.of("started", "Parked on the base"), events);
    }

    @Test
    void reports_a_failure_when_stopping_the_routine_ends_the_charge() {
        park.request(now);
        run(10);
        robot.isCharging = true;
        run(7);
        robot.isCharging = false;
        run(2);
        assertEquals("failed: charging stopped after docking", state());
    }

    @Test
    void does_not_deadlock_when_buddyos_answers_before_stop_returns() throws InterruptedException {
        List<Thread> handlers = new ArrayList<>();
        answers = answer -> {
            Thread handler = new Thread(answer);
            handlers.add(handler);
            handler.start();
        };
        AtomicBoolean isStopStuck = new AtomicBoolean();
        robot.duringDockingStop = () -> isStopStuck.set(!answersFromAnotherThread(robot.dockingListener));
        park.request(now);
        run(10);
        robot.isCharging = true;
        run(7);

        assertTrue(robot.saw("dock:stop"));
        assertFalse(isStopStuck.get());
        for (Thread handler : handlers) {
            handler.join(ANSWER_WAIT_MS);
        }
        run(11);
        assertEquals("parked", state());
    }

    /** Reports the cancellation as BuddyOS does. False when the report did not come back in time. */
    private static boolean answersFromAnotherThread(Docking.Listener listener) {
        Thread buddyOs = new Thread(() -> listener.onFailed("cancelled"));
        buddyOs.start();
        try {
            buddyOs.join(ANSWER_WAIT_MS);
        } catch (InterruptedException error) {
            throw new IllegalStateException(error);
        }
        return !buddyOs.isAlive();
    }

    @Test
    void does_nothing_when_already_charging() {
        robot.isCharging = true;
        assertNull(park.request(now));
        run(10);
        assertFalse(robot.saw("dock"));
        assertEquals("parked", state());
    }

    @Test
    void gives_up_after_the_time_limit() {
        park.request(now);
        run(AutoPark.PARKING_TIMEOUT_MS / SECOND + 1);
        assertTrue(robot.saw("dock:stop"));
        assertTrue(state().startsWith("failed: not parked"), state());
    }

    @Test
    void reports_what_the_routine_could_not_do() {
        park.request(now);
        run(5);
        robot.dockingListener.onFailed("Cannot find docking station BLE");
        assertEquals("failed: Cannot find docking station BLE", state());
    }

    @Test
    void ignores_a_late_answer_from_a_cancelled_routine() {
        park.request(now);
        run(5);
        park.cancel(now);
        robot.dockingListener.onFailed("cancelled");
        assertEquals("away", state());
    }

    @Test
    void returns_by_itself_when_the_battery_is_low_and_nobody_uses_the_robot() {
        robot.battery = 15;
        run(20);
        assertTrue(events.isEmpty());
        run(15);
        assertEquals(List.of("started"), events);
    }

    @Test
    void stays_put_while_somebody_uses_it_or_when_switched_off_or_when_the_battery_is_fine() {
        robot.battery = 15;
        run(120, true);
        park.configure(false, 20);
        run(120);
        park.configure(true, 20);
        robot.battery = 21;
        run(120);
        robot.battery = 0; // not read yet
        run(120);
        assertTrue(events.isEmpty());
    }

    @Test
    void waits_after_a_cancel_before_returning_by_itself_again() {
        robot.battery = 15;
        run(35);
        park.cancel(now);
        run(AutoPark.RETRY_AFTER_MS / SECOND - 5);
        assertEquals(2, events.size());
        run(60);
        assertEquals("started", events.get(2));
    }

    @Test
    void stops_trying_after_repeated_failures() {
        robot.battery = 15;
        run(3 * 3_600);
        assertEquals(AutoPark.MAX_FAILURES, events.stream().filter("started"::equals).count());
        assertTrue(events.get(events.size() - 1).endsWith("automatic return paused"));
    }

    private void run(long seconds) {
        run(seconds, false);
    }

    private void run(long seconds, boolean isInUse) {
        for (long second = 0; second < seconds; second++) {
            now += SECOND;
            park.tick(now, isInUse);
        }
    }

    private String state() {
        JsonObject metrics = new JsonObject();
        park.addReadings(metrics);
        return metrics.get("parking").getAsString();
    }

    static final class FakeSettings implements AutoPark.Settings {
        private boolean isAutomatic = true;
        private int threshold = AutoPark.DEFAULT_THRESHOLD_PERCENT;

        @Override
        public boolean isAutomatic() {
            return isAutomatic;
        }

        @Override
        public int thresholdPercent() {
            return threshold;
        }

        @Override
        public void save(boolean automatic, int thresholdPercent) {
            isAutomatic = automatic;
            threshold = thresholdPercent;
        }
    }
}
