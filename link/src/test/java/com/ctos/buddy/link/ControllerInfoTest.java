package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ControllerInfoTest {
    @Test
    void a_person_in_control_is_made_known() {
        assertTrue(new ControllerInfo(true, "Alice", "operator").isPersonInControl());
    }

    @Test
    void an_agent_in_control_is_not_a_takeover() {
        ControllerInfo agent = new ControllerInfo(true, "API key monika", "operator", true);
        assertTrue(agent.active);
        assertFalse(agent.isPersonInControl());
    }

    @Test
    void nobody_in_control_is_not_a_takeover() {
        assertFalse(ControllerInfo.none().isPersonInControl());
    }
}
