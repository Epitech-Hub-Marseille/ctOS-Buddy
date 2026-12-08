package com.ctos.buddy.link.people;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Who this robot may keep the face of, and who it recognises. The server's list is the authority.
 * The robot keeps a copy, so removals and expiry still happen while it is offline.
 */
public final class PeopleRegistry {
    /** Labels this app saves start with this, faces of other apps are never touched. */
    public static final String LABEL_PREFIX = "ppl-";
    /**
     * Lowest similarity taken as a match. The recogniser always names its closest face, even for a
     * stranger. OpenCV suggests 0.363 for this model, this is stricter. Not yet measured on a robot.
     */
    static final double MIN_SCORE = 0.40;
    /** A face just taken may be missing from a list the server sent before it heard of it. */
    static final long NEW_FACE_GRACE_MS = 60_000;

    private final PeopleStore store;
    private final LongSupplier clock;
    private final Map<String, Person> listed = new LinkedHashMap<>();
    private final Map<String, Person> justLearned = new HashMap<>();
    /** False until a list was received once: without one, no saved face can be called unwanted. */
    private boolean isListKnown;

    public PeopleRegistry(PeopleStore store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
        load(store.load());
    }

    public synchronized void replace(List<Person> people) {
        listed.clear();
        for (Person person : people) {
            // A card is not carried over: the server sends it again after the list, and no longer
            // does once it may not be shown.
            listed.put(person.id, person);
            justLearned.remove(person.id);
        }
        isListKnown = true;
        save();
    }

    public synchronized void addCard(String id, ProfileCard card) {
        Person person = listed.get(id);
        if (person != null) {
            listed.put(id, person.withCard(card));
            save();
        }
    }

    /** The server was removed or revoked this robot: nobody's face may stay. */
    public synchronized void forgetEveryone() {
        justLearned.clear();
        replace(new ArrayList<>());
    }

    synchronized void remember(EnrolmentRequest request) {
        long until = clock.getAsLong() + NEW_FACE_GRACE_MS;
        justLearned.put(request.personId, new Person(request.personId, request.name, request.role, until));
    }

    /** The person with this id, or null when unknown or expired. */
    synchronized Person find(String id) {
        Person person = justLearned.containsKey(id) ? justLearned.get(id) : listed.get(id);
        return person != null && person.expiresAtMs > clock.getAsLong() ? person : null;
    }

    /** The name of an enrolled person, or null when unknown or expired. */
    public String nameOf(String id) {
        Person person = find(id);
        return person != null ? person.name : null;
    }

    /** The person this sighting is close enough to be, or null. */
    synchronized Person recognise(Sighting sighting) {
        return sighting.score >= MIN_SCORE ? find(sighting.label) : null;
    }

    /** Removes every face this app saved for someone who is no longer listed. */
    public void removeUnlisted(FaceDatabase faces) throws FaceException {
        if (!isListKnown()) {
            return;
        }
        dropExpired();
        List<String> labels = faces.labels();
        // From the end, so a removal does not move the faces still to be checked.
        for (int index = labels.size() - 1; index >= 0; index--) {
            String label = labels.get(index);
            if (label.startsWith(LABEL_PREFIX) && find(label) == null) {
                faces.forget(index, label);
            }
        }
    }

    /** One line for the operator, for example "Seen: Ada Martin (admin), 1 unknown face". */
    public String describe(List<Sighting> sightings) {
        List<Person> people = new ArrayList<>();
        for (Sighting sighting : sightings) {
            people.add(recognise(sighting));
        }
        return summarise(people);
    }

    /** The same line for the faces of the recognition view. */
    public static String describeTags(List<FaceTag> tags) {
        List<Person> people = new ArrayList<>();
        for (FaceTag tag : tags) {
            people.add(tag.person);
        }
        return summarise(people);
    }

    /** @param people one entry per face, null for a face that is not recognised */
    private static String summarise(List<Person> people) {
        List<String> seen = new ArrayList<>();
        int unknown = 0;
        for (Person person : people) {
            if (person != null) {
                seen.add(person.name + " (" + person.role + ")");
            } else {
                unknown++;
            }
        }
        if (unknown > 0) {
            seen.add(unknown == 1 ? "1 unknown face" : unknown + " unknown faces");
        }
        return seen.isEmpty() ? "No face seen" : "Seen: " + String.join(", ", seen);
    }

    /** The card of an expired consent, with its photo, must not stay either, also while the server is out of reach. */
    private synchronized void dropExpired() {
        if (listed.values().removeIf(person -> person.expiresAtMs <= clock.getAsLong())) {
            save();
        }
    }

    private void save() {
        store.save(new Gson().toJson(listed.values().toArray(new Person[0])));
    }

    private synchronized boolean isListKnown() {
        return isListKnown;
    }

    private void load(String saved) {
        if (saved == null) {
            return;
        }
        try {
            Person[] people = new Gson().fromJson(saved, Person[].class);
            for (Person person : Arrays.asList(people)) {
                listed.put(person.id, person);
            }
            isListKnown = true;
        } catch (JsonSyntaxException | NullPointerException damaged) {
            // An unreadable copy counts as never received, the server sends the list again.
            listed.clear();
        }
    }
}
