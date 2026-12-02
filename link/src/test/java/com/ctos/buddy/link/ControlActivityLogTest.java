package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class ControlActivityLogTest {
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final ControlActivityLog log = new ControlActivityLog(now::get);

    private static ControllerInfo controller(String name) {
        return new ControllerInfo(true, name, "operator");
    }

    @Test
    void recordsNothingWhileNobodyIsInControl() {
        log.event("Camera on");
        log.commandReceived("speak", false);
        log.commandFailed("speak", "no");
        assertTrue(log.lines().isEmpty());
    }

    @Test
    void recordsTheTakeoverAndWhatHappensDuringIt() {
        log.onController(controller("Camille"));
        log.commandReceived("speak", false);
        log.commandSucceeded("speak");
        assertEquals(3, log.lines().size());
        assertTrue(log.lines().get(0).endsWith("Control taken by Camille (operator)"));
        assertTrue(log.lines().get(2).endsWith("[ OK ] Order speak done"));
    }

    @Test
    void isEmptiedWhenControlEnds() {
        log.onController(controller("Camille"));
        log.onController(ControllerInfo.none());
        assertTrue(log.lines().isEmpty());
    }

    @Test
    void doesNotRepeatTheTakeoverWhenTheSameControllerIsAnnouncedAgain() {
        log.onController(controller("Camille"));
        log.onController(controller("Camille"));
        log.onController(controller("Alex"));
        assertEquals(2, log.lines().size());
    }

    @Test
    void writesOneLinePerBurstOfLiveControl() {
        log.onController(controller("Camille"));
        for (int tick = 0; tick < 30; tick++) {
            now.addAndGet(100);
            log.commandReceived("drive", true);
        }
        now.addAndGet(ControlActivityLog.LIVE_CONTROL_BURST_GAP_MS);
        log.commandReceived("drive", true);
        assertEquals(3, log.lines().size());
    }

    @Test
    void keepsOnlyTheNewestLines() {
        log.onController(controller("Camille"));
        for (int index = 0; index < 40; index++) {
            log.event("event " + index);
        }
        assertEquals(ControlActivityLog.MAX_LINES, log.lines().size());
        assertTrue(log.lines().get(ControlActivityLog.MAX_LINES - 1).endsWith("event 39"));
    }
}
