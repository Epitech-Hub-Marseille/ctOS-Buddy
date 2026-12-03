package com.ctos.buddy.link.people;

/** Keeps the list of people across restarts. */
public interface PeopleStore {
    /** The last saved text, or null when nothing was ever saved. */
    String load();

    void save(String text);
}
