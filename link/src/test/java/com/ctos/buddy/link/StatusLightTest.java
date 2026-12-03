package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class StatusLightTest {
    private final StatusLight light = new StatusLight();

    @Test
    void shows_red_while_controlled_even_when_charging() {
        assertEquals(StatusLight.Colour.GREEN, light.change(false, true));
        assertEquals(StatusLight.Colour.RED, light.change(true, true));
        assertEquals(StatusLight.Colour.GREEN, light.change(false, true));
        assertEquals(StatusLight.Colour.NEUTRAL, light.change(false, false));
    }

    @Test
    void reports_a_state_only_once() {
        assertNull(light.change(false, false));
        light.change(true, false);
        assertNull(light.change(true, true));
    }

    @Test
    void shows_the_colour_again_after_the_robot_was_out_of_reach() {
        light.change(true, false);
        light.forget();
        assertEquals(StatusLight.Colour.RED, light.change(true, false));
    }
}
