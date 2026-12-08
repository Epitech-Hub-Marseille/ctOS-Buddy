package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class CentralFacesTest {
    private static final byte[] PICTURE = {1, 2, 3};

    private long now = 1_000;
    private final List<String> sent = new ArrayList<>();
    private CentralFaces central;
    /** What the server does with a look: null for silence. */
    private Boolean isFailing = false;

    private CentralFaces create() {
        central = new CentralFaces((ref, personId, jpeg, isFromVideo) -> {
            sent.add(personId == null ? "look" : personId);
            if (personId == null && isFailing != null) {
                central.answer(ref, isFailing, Collections.singletonList(
                        new FaceObservation(new FaceBox(0, 0, 1, 1), new Sighting("ppl-1", 0.8))));
            }
            return true;
        }, () -> now);
        central.setOffered(true);
        return central;
    }

    @Test
    void gives_the_faces_the_server_found() throws FaceException {
        assertEquals("ppl-1", create().look(PICTURE).get(0).sighting.label);
    }

    @Test
    void leaves_the_server_alone_for_a_while_after_several_failures() throws FaceException {
        create();
        isFailing = true;
        for (int look = 0; look < CentralFaces.MISSES_BEFORE_PAUSE; look++) {
            assertNull(central.look(PICTURE));
        }
        assertFalse(central.isAvailable());
        now += CentralFaces.PAUSE_MS;
        assertTrue(central.isAvailable());
    }

    @Test
    void gives_up_on_a_silent_server_and_ignores_its_late_answer() throws FaceException {
        create();
        isFailing = null;
        assertNull(central.look(PICTURE));
        central.answer(0, false, Collections.emptyList());
        assertNull(central.look(PICTURE));
    }

    @Test
    void sends_nothing_to_a_server_that_does_not_recognise() {
        create().setOffered(false);
        central.offerSample("ppl-1", PICTURE);
        assertFalse(central.isAvailable());
        assertTrue(sent.isEmpty());
    }
}
