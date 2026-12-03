package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FaceTrackerTest {
    private static final String ADA = "ppl-00000000000a";
    private static final String BOB = "ppl-00000000000b";
    private static final FaceBox HERE = new FaceBox(0.40f, 0.30f, 0.55f, 0.55f);
    private static final FaceBox SLIGHTLY_MOVED = new FaceBox(0.42f, 0.30f, 0.57f, 0.55f);
    private static final FaceBox ELSEWHERE = new FaceBox(0.05f, 0.30f, 0.20f, 0.55f);

    private final PeopleRegistry registry = new PeopleRegistry(new MemoryStore(), () -> 0);
    private final FaceTracker tracker = new FaceTracker(registry);

    FaceTrackerTest() {
        registry.replace(List.of(new Person(ADA, "Ada", "admin", Long.MAX_VALUE), new Person(BOB, "Bob", "normal", Long.MAX_VALUE)));
    }

    private static FaceObservation face(FaceBox box, String label, double score) {
        return new FaceObservation(box, new Sighting(label, score));
    }

    private List<String> titles(long now, FaceObservation... faces) {
        List<String> titles = new ArrayList<>();
        for (FaceTag tag : tracker.update(List.of(faces), now)) {
            titles.add(tag.title());
        }
        return titles;
    }

    @Test
    void names_every_recognised_face_and_marks_the_others_unknown() {
        List<String> titles = titles(0, face(HERE, ADA, 0.7), face(ELSEWHERE, BOB, 0.1));

        assertEquals(List.of("Ada", "Unknown"), titles);
    }

    @Test
    void keeps_the_name_on_a_face_through_a_weak_picture() {
        titles(0, face(HERE, ADA, 0.7));

        assertEquals(List.of("Ada"), titles(500, face(SLIGHTLY_MOVED, ADA, 0.2)));
        assertEquals(List.of("Unknown"), titles(FaceTracker.NAME_HELD_MS, face(SLIGHTLY_MOVED, ADA, 0.2)));
    }

    @Test
    void compares_a_new_face_at_once_and_a_named_one_only_now_and_then() {
        assertTrue(tracker.needsComparison(HERE, 0));
        titles(0, face(HERE, ADA, 0.7));

        assertFalse(tracker.needsComparison(SLIGHTLY_MOVED, FaceTracker.NAMED_RECHECK_MS - 1));
        assertTrue(tracker.needsComparison(SLIGHTLY_MOVED, FaceTracker.NAMED_RECHECK_MS));
        assertTrue(tracker.needsComparison(ELSEWHERE, 1));
    }

    @Test
    void keeps_the_name_on_a_face_that_was_only_located() {
        titles(0, face(HERE, ADA, 0.7));

        assertEquals(List.of("Ada"), titles(200, new FaceObservation(SLIGHTLY_MOVED, null)));
    }

    @Test
    void tells_a_match_of_this_picture_from_a_name_carried_over() {
        assertTrue(tracker.update(List.of(face(HERE, ADA, 0.7)), 0).get(0).isMatchedNow());
        assertFalse(tracker.update(List.of(new FaceObservation(HERE, null)), 200).get(0).isMatchedNow());
        assertFalse(tracker.update(List.of(face(HERE, ADA, 0.2)), 400).get(0).isMatchedNow());
    }

    @Test
    void does_not_hand_a_name_to_a_face_somewhere_else() {
        titles(0, face(HERE, ADA, 0.7));

        assertEquals(List.of("Unknown"), titles(100, face(ELSEWHERE, ADA, 0.2)));
    }

    @Test
    void names_a_person_on_the_best_face_only() {
        assertEquals(List.of("Ada", "Unknown"), titles(0, face(ELSEWHERE, ADA, 0.5), face(HERE, ADA, 0.8)));
    }

    @Test
    void drops_the_name_at_once_when_the_person_is_deleted() {
        titles(0, face(HERE, ADA, 0.7));
        registry.replace(List.of());

        assertEquals(List.of("Unknown"), titles(100, face(HERE, ADA, 0.7)));
    }
}
