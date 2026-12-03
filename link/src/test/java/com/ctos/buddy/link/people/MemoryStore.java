package com.ctos.buddy.link.people;

final class MemoryStore implements PeopleStore {
    String text;

    @Override
    public String load() {
        return text;
    }

    @Override
    public void save(String newText) {
        text = newText;
    }
}
