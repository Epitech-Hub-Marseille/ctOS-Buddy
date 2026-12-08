package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class PeopleRegistryTest {
    private static final String ADA = "ppl-000000000001";
    private static final String BOB = "ppl-000000000002";

    private final AtomicLong now = new AtomicLong(1_000);
    private final MemoryStore store = new MemoryStore();
    private final FakeFaces faces = new FakeFaces();
    private final PeopleRegistry registry = new PeopleRegistry(store, now::get);

    private Person person(String id, String name) {
        return new Person(id, name, "admin", now.get() + 10_000_000);
    }

    @Test
    void removes_its_own_faces_that_are_no_longer_listed_and_leaves_other_apps_alone() throws Exception {
        faces.saved.addAll(List.of(BOB, "someone else", ADA, BOB));

        registry.replace(List.of(person(ADA, "Ada")));
        registry.removeUnlisted(faces);

        assertEquals(List.of("someone else", ADA), faces.saved);
    }

    @Test
    void removes_nothing_before_it_ever_received_a_list() throws Exception {
        faces.saved.add(ADA);

        registry.removeUnlisted(faces);

        assertEquals(List.of(ADA), faces.saved);
    }

    @Test
    void removes_a_face_when_its_consent_expires_even_offline_and_after_a_restart() throws Exception {
        registry.replace(List.of(new Person(ADA, "Ada", "normal", 5_000)));
        faces.saved.add(ADA);
        PeopleRegistry restarted = new PeopleRegistry(store, now::get);

        restarted.removeUnlisted(faces);
        assertEquals(List.of(ADA), faces.saved);
        now.set(6_000);
        restarted.removeUnlisted(faces);

        assertEquals(List.of(), faces.saved);
    }

    @Test
    void keeps_a_new_face_for_a_moment_although_the_list_does_not_have_it_yet() throws Exception {
        registry.remember(new EnrolmentRequest(ADA, "Ada", "admin", "operator"));
        faces.saved.add(ADA);

        registry.replace(List.of());
        registry.removeUnlisted(faces);
        assertEquals(List.of(ADA), faces.saved);
        now.addAndGet(PeopleRegistry.NEW_FACE_GRACE_MS);
        registry.removeUnlisted(faces);

        assertEquals(List.of(), faces.saved);
    }

    @Test
    void forgets_everyone_on_request() throws Exception {
        registry.replace(List.of(person(ADA, "Ada")));
        faces.saved.add(ADA);

        registry.forgetEveryone();
        registry.removeUnlisted(faces);

        assertEquals(List.of(), faces.saved);
    }

    @Test
    void names_only_listed_people_who_look_alike_enough() {
        registry.replace(List.of(person(ADA, "Ada")));
        double alike = PeopleRegistry.MIN_SCORE + 0.1;

        String line = registry.describe(List.of(new Sighting(ADA, alike),
                new Sighting(ADA, PeopleRegistry.MIN_SCORE - 0.1), new Sighting(BOB, alike)));

        assertEquals("Seen: Ada (admin), 2 unknown faces", line);
        assertEquals("No face seen", registry.describe(List.of()));
    }

    @Test
    void forgetsACardUntilTheServerSendsItAgain() {
        PeopleRegistry registry = new PeopleRegistry(new MemoryStore(), now::get);
        registry.replace(List.of(new Person(ADA, "Ada", "admin", Long.MAX_VALUE)));
        registry.addCard(ADA, new ProfileCard("Engineer", List.of(), List.of(), "/9j/AAAA"));
        assertEquals("Engineer", registry.find(ADA).card.title);

        registry.replace(List.of(new Person(ADA, "Ada", "admin", Long.MAX_VALUE)));
        assertNull(registry.find(ADA).card);
    }
}
