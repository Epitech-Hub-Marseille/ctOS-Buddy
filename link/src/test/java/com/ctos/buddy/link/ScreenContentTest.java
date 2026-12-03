package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScreenContentTest {
    private final ScreenContent<String> content = new ScreenContent<>();
    private final ControllerInfo alice = new ControllerInfo(true, "Alice", "operator");

    @Test
    void shows_a_new_picture_and_lets_the_person_go_back_to_the_log() {
        content.onController(alice);
        assertTrue(content.showPicture("map"));
        assertTrue(content.isPictureSelected());

        content.select(false);
        assertFalse(content.isPictureSelected());
        content.select(true);
        assertEquals("map", content.picture());
        assertTrue(content.isPictureSelected());
    }

    @Test
    void drops_the_picture_when_control_ends() {
        content.onController(alice);
        content.showPicture("map");
        content.onController(ControllerInfo.none());

        assertNull(content.picture());
        assertFalse(content.isPictureSelected());
    }

    @Test
    void drops_the_picture_when_somebody_else_takes_over() {
        content.onController(alice);
        content.showPicture("map");
        content.onController(new ControllerInfo(true, "Bob", "admin"));

        assertNull(content.picture());
    }

    @Test
    void takes_no_picture_while_nobody_is_in_control() {
        assertFalse(content.showPicture("map"));
        assertNull(content.picture());
    }
}
