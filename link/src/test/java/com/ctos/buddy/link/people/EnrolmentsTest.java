package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EnrolmentsTest {
    private static final EnrolmentRequest ADA = new EnrolmentRequest("ppl-000000000001", "Ada", "admin", "Camille");

    private final FakeFaces faces = new FakeFaces();
    private final List<String> answers = new ArrayList<>();
    private final List<String> checklists = new ArrayList<>();
    private EnrolmentProgress screen;
    private EnrolmentRequest shown;
    private FaceDatabase available = faces;
    private final Enrolments enrolments = new Enrolments(new PeopleRegistry(new MemoryStore(), () -> 0),
            () -> available, Runnable::run, new Enrolments.Listener() {
        @Override
        public void onQuestion(EnrolmentRequest question) {
            shown = question;
        }

        @Override
        public void onProgress(EnrolmentProgress progress) {
            screen = progress;
            if (progress != null) {
                checklists.add(String.join(" | ", progress.checklist()));
            }
        }

        @Override
        public void onSamples(String personId, List<byte[]> pictures) {
            answers.add(pictures.size() + " samples");
        }

        @Override
        public void onAnswer(String personId, String outcome, String photo, String message) {
            answers.add(outcome + (photo != null ? " with photo" : "") + (message != null ? ": " + message : ""));
        }
    });

    @Test
    void takes_the_face_only_after_the_person_accepted() {
        enrolments.ask(ADA, 0);
        assertEquals(ADA, shown);
        assertEquals(List.of(), faces.saved);

        enrolments.accept(ADA.personId);

        assertNull(shown);
        assertEquals(List.of(ADA.personId), faces.saved);
        assertEquals(List.of("accepted with photo"), answers);
    }

    @Test
    void gives_the_server_pictures_before_the_answer_when_the_person_was_told() {
        enrolments.ask(new EnrolmentRequest(ADA.personId, "Ada", "admin", "Camille", true), 0);

        enrolments.accept(ADA.personId);

        assertEquals(List.of("2 samples", "accepted with photo"), answers);
    }

    @Test
    void shows_each_step_and_ticks_them_all_off_when_done() {
        enrolments.ask(ADA, 0);

        enrolments.accept(ADA.personId);

        assertEquals("[ OK ] 1. Your consent | [ OK ] 2. Starting the camera | [ >> ] 3. Taking your pictures"
                + " | [    ] 4. Saving your face", checklists.get(1));
        assertEquals(EnrolmentProgress.State.DONE, screen.state);
        assertTrue(checklists.get(2).endsWith("[ OK ] 4. Saving your face"), checklists.get(2));
    }

    @Test
    void replaces_the_pictures_of_an_earlier_enrolment() {
        faces.saved.addAll(List.of(ADA.personId, "ppl-000000000002", ADA.personId));
        faces.pictures = 3;
        enrolments.ask(ADA, 0);

        enrolments.accept(ADA.personId);

        assertEquals(List.of("ppl-000000000002", ADA.personId, ADA.personId, ADA.personId), faces.saved);
    }

    @Test
    void keeps_only_the_earlier_pictures_when_a_new_enrolment_fails() {
        faces.saved.addAll(List.of(ADA.personId, "ppl-000000000002"));
        faces.pictures = 2;
        faces.problem = "Time ran out";
        enrolments.ask(ADA, 0);

        enrolments.accept(ADA.personId);

        assertEquals(List.of(ADA.personId, "ppl-000000000002"), faces.saved);
    }

    @Test
    void shows_at_which_step_it_failed_and_why() {
        faces.problem = "No face seen";
        enrolments.ask(ADA, 0);

        enrolments.accept(ADA.personId);

        assertTrue(screen.checklist().get(2).startsWith("[ !! ]"), screen.checklist().toString());
        assertEquals("No face seen. Nothing was saved", screen.instruction);
    }

    @Test
    void takes_the_result_off_the_screen_after_a_while() {
        enrolments.ask(ADA, 0);
        enrolments.accept(ADA.personId);

        enrolments.tick(1_000);
        enrolments.tick(1_000 + Enrolments.RESULT_SHOWN_MS - 1);
        assertEquals(EnrolmentProgress.State.DONE, screen.state);
        enrolments.tick(1_000 + Enrolments.RESULT_SHOWN_MS);

        assertNull(screen);
    }

    @Test
    void takes_nothing_when_the_person_declines() {
        enrolments.ask(ADA, 0);

        enrolments.decline(ADA.personId);
        enrolments.accept(ADA.personId);

        assertEquals(List.of(), faces.saved);
        assertEquals(List.of("declined"), answers);
    }

    @Test
    void ignores_a_button_that_belonged_to_another_question() {
        enrolments.ask(ADA, 0);

        enrolments.accept("ppl-000000000002");

        assertEquals(List.of(), faces.saved);
        assertEquals(ADA, shown);
    }

    @Test
    void gives_up_when_nobody_answers() {
        enrolments.ask(ADA, 0);

        enrolments.tick(Enrolments.CONSENT_TIMEOUT_MS - 1);
        assertEquals(List.of(), answers);
        enrolments.tick(Enrolments.CONSENT_TIMEOUT_MS);

        assertNull(shown);
        assertEquals(List.of("failed: Nobody answered on the robot"), answers);
    }

    @Test
    void does_not_ask_while_the_question_could_not_be_seen() {
        available = null;

        enrolments.ask(ADA, 0);

        assertNull(shown);
        assertEquals(1, answers.size());
    }

    @Test
    void reports_why_a_face_could_not_be_taken() {
        faces.problem = "Two faces in the picture";
        enrolments.ask(ADA, 0);

        enrolments.accept(ADA.personId);

        assertEquals(List.of("failed: Two faces in the picture"), answers);
    }
}
