package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ProfilerScaleTest {
    @Test
    void makes_the_card_about_as_tall_as_the_face() {
        assertEquals(0.12f, ProfilerScale.of(0.12f) * ProfilerScale.CARD_HEIGHT, 0.001f);
    }

    @Test
    void stays_readable_for_a_far_face_and_small_for_a_close_one() {
        assertEquals(ProfilerScale.SMALLEST, ProfilerScale.of(0.02f), 0);
        assertEquals(ProfilerScale.LARGEST, ProfilerScale.of(0.8f), 0);
    }
}
