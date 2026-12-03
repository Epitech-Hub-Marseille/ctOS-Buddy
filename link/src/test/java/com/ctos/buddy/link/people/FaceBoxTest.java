package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class FaceBoxTest {
    private static float[] place(FaceBox box) {
        return box.placeLabel(30, 10, 1, 100, 100);
    }

    @Test
    void puts_the_label_beside_the_face() {
        assertArrayEquals(new float[] {51, 20}, place(new FaceBox(30, 20, 50, 40)));
    }

    @Test
    void moves_the_label_to_the_left_near_the_right_border() {
        assertArrayEquals(new float[] {49, 20}, place(new FaceBox(80, 20, 95, 40)));
    }

    @Test
    void puts_the_label_under_a_face_that_fills_the_width() {
        assertArrayEquals(new float[] {10, 41}, place(new FaceBox(10, 20, 90, 40)));
    }
}
