package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecognitionModeTest {
    private final List<String> events = new ArrayList<>();
    private final RecognitionMode mode = new RecognitionMode(new RecognitionMode.Listener() {
        @Override
        public void onStarted(String operator) {
            events.add("started by " + operator);
        }

        @Override
        public void onStopped(String reason) {
            events.add("stopped");
        }
    });

    @Test
    void ends_a_console_view_when_nobody_watches_any_more() {
        mode.start("Camille", 0);

        mode.onVideoStopped();

        assertEquals(List.of("started by Camille", "stopped"), events);
    }

    @Test
    void keeps_a_view_started_on_the_robot_when_a_watcher_leaves() {
        mode.start(null, 0);

        mode.onVideoStopped();

        assertEquals(List.of("started by null"), events);
    }

    @Test
    void ends_after_the_time_limit() {
        mode.start(null, 0);

        mode.tick(RecognitionMode.LIMIT_MS - 1);
        mode.tick(RecognitionMode.LIMIT_MS);

        assertEquals(List.of("started by null", "stopped"), events);
    }
}
