package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class PhotoCropTest {
    private static String of(PhotoCrop crop) {
        return crop.left + "," + crop.top + " " + crop.width + "x" + crop.height;
    }

    @Test
    void adds_room_around_a_face_given_in_pixels() {
        assertEquals("70,70 160x160", of(PhotoCrop.around(new float[] {100, 100, 200, 200}, 1024, 768)));
    }

    @Test
    void accepts_fractions_and_stays_inside_the_picture() {
        assertEquals("0,0 650x650", of(PhotoCrop.around(new float[] {0f, 0f, 0.5f, 0.5f}, 1000, 1000)));
    }

    @Test
    void gives_nothing_for_an_empty_face() {
        assertNull(PhotoCrop.around(new float[] {200, 200, 100, 100}, 1024, 768));
    }
}
