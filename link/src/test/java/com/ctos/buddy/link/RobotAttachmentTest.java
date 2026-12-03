package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RobotAttachmentTest {
    private final List<String> calls = new ArrayList<>();
    private int built = 0;
    private final RobotAttachment<String> attachment = new RobotAttachment<>(
            () -> "robot " + (++built), robot -> calls.add("attach " + robot), () -> calls.add("detach"));

    @Test
    void attaches_the_robot_again_after_a_pause_without_a_stop() {
        attachment.onSdkReady();
        attachment.onPause();
        attachment.onResume();

        assertEquals(List.of("attach robot 1", "detach", "attach robot 2"), calls);
    }

    @Test
    void waits_for_the_sdk_before_attaching() {
        attachment.onResume();

        assertEquals(List.of(), calls);
    }

    @Test
    void attaches_once_when_the_sdk_repeats_its_ready_call_before_resume() {
        attachment.onSdkReady();
        attachment.onPause();
        attachment.onSdkReady();
        attachment.onResume();

        assertEquals(List.of("attach robot 1", "detach", "attach robot 2"), calls);
    }
}
