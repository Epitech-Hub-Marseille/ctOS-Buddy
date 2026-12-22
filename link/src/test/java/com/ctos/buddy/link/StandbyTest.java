package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class StandbyTest {
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final Standby standby = new Standby(now::get);

    private void pass(long milliseconds) {
        now.addAndGet(milliseconds);
    }

    @Test
    void standsByAfterTheIdleTime() {
        pass(Standby.IDLE_BEFORE_STANDBY_MS - 1);
        assertEquals(Standby.Stage.AWAKE, standby.stage(false));
        pass(1);
        assertEquals(Standby.Stage.STANDING_BY, standby.stage(false));
    }

    @Test
    void turnsBlackAfterStandingBy() {
        pass(Standby.IDLE_BEFORE_STANDBY_MS + Standby.STANDBY_BEFORE_BLACK_MS - 1);
        assertEquals(Standby.Stage.STANDING_BY, standby.stage(false));
        pass(1);
        assertEquals(Standby.Stage.BLACK, standby.stage(false));
    }

    @Test
    void wakingShowsTheNormalScreenAgain() {
        pass(3_600_000);
        standby.wake();
        assertEquals(Standby.Stage.AWAKE, standby.stage(false));
    }

    @Test
    void staysAwakeWhileInUseAndCountsFromTheEndOfIt() {
        pass(3_600_000);
        assertEquals(Standby.Stage.AWAKE, standby.stage(true));
        pass(Standby.IDLE_BEFORE_STANDBY_MS - 1);
        assertEquals(Standby.Stage.AWAKE, standby.stage(false));
    }

    @Test
    void waitsAsLongAsThePreferencesSay() {
        standby.setIdleBeforeStandbyMs(5 * 60_000);
        pass(5 * 60_000 - 1);
        assertEquals(Standby.Stage.AWAKE, standby.stage(false));
        pass(1);
        assertEquals(Standby.Stage.STANDING_BY, standby.stage(false));
    }

    @Test
    void neverStandsByTooSoonWhateverIsSet() {
        standby.setIdleBeforeStandbyMs(0);
        pass(Standby.IDLE_BEFORE_STANDBY_MS / 2 - 1);
        assertEquals(Standby.Stage.AWAKE, standby.stage(false));
    }
}
