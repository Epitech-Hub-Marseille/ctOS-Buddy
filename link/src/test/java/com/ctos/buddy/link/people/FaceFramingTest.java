package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FaceFramingTest {
    private static FaceFraming of(float left, float top, float right, float bottom) {
        return FaceFraming.of(1, new float[] {left, top, right, bottom}, 1024, 768);
    }

    @Test
    void says_that_the_face_the_robot_could_not_save_was_cut_off_at_the_top() {
        // Positions the robot reported when saving failed.
        assertEquals(FaceFraming.CUT_AT_TOP, of(0.4336f, -0.0012f, 0.5478f, 0.2497f));
    }

    @Test
    void names_the_other_borders() {
        assertEquals(FaceFraming.CUT_AT_BOTTOM, of(0.4f, 0.7f, 0.6f, 0.999f));
        assertEquals(FaceFraming.CUT_AT_SIDE, of(0.001f, 0.3f, 0.2f, 0.6f));
        assertEquals(FaceFraming.GOOD, of(0.43f, 0.2f, 0.55f, 0.45f));
    }

    @Test
    void wants_exactly_one_face() {
        assertEquals(FaceFraming.NOBODY, FaceFraming.of(0, null, 1024, 768));
        assertEquals(FaceFraming.SEVERAL, FaceFraming.of(2, null, 1024, 768));
    }
}
