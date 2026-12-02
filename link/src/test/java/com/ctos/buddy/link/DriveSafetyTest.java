package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DriveSafetyTest {
    @Test
    void limits_speeds_to_the_contract_range() {
        DriveSafety safety = new DriveSafety();

        assertArrayEquals(new double[] {0.5, -1.0}, safety.onDrive(3, -9, 0));
    }

    @Test
    void stops_once_when_commands_stop_arriving() {
        DriveSafety safety = new DriveSafety();
        safety.onDrive(0.3, 0, 1_000);

        assertFalse(safety.shouldStop(1_000 + DriveSafety.COMMAND_TIMEOUT_MS - 1));
        assertTrue(safety.shouldStop(1_000 + DriveSafety.COMMAND_TIMEOUT_MS));
        assertFalse(safety.shouldStop(5_000));
    }

    @Test
    void does_not_stop_a_robot_that_was_told_to_stand_still() {
        DriveSafety safety = new DriveSafety();
        safety.onDrive(0, 0, 1_000);

        assertFalse(safety.shouldStop(9_000));
    }

    @Test
    void stops_at_the_next_check_when_the_controller_leaves() {
        DriveSafety safety = new DriveSafety();
        safety.onDrive(0.3, 0, 1_000);
        safety.forceStopOnNextCheck();

        assertTrue(safety.shouldStop(1_001));
    }
}
