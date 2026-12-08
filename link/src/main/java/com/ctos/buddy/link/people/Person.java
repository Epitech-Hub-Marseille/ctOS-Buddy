package com.ctos.buddy.link.people;

/** Someone who consented to be recognised, as listed by the server in people.sync. */
public final class Person {
    public final String id;
    public final String name;
    /** admin, operator or normal. A label only, it grants nothing on the robot. */
    public final String role;
    public final long expiresAtMs;
    /** Null until the server sends one, which it only does with the person's consent. */
    public final ProfileCard card;

    public Person(String id, String name, String role, long expiresAtMs) {
        this(id, name, role, expiresAtMs, null);
    }

    private Person(String id, String name, String role, long expiresAtMs, ProfileCard card) {
        this.id = id;
        this.name = name;
        this.role = role;
        this.expiresAtMs = expiresAtMs;
        this.card = card;
    }

    Person withCard(ProfileCard newCard) {
        return new Person(id, name, role, expiresAtMs, newCard);
    }
}
