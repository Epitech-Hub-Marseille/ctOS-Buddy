package com.ctos.buddy.app;

import android.content.Context;
import android.content.SharedPreferences;
import com.ctos.buddy.link.people.PeopleStore;

/** The robot's copy of the people it may recognise, in the private storage of the app. */
final class SavedPeople implements PeopleStore {
    private static final String FILE = "people";
    private static final String LIST = "list";

    private final SharedPreferences preferences;

    SavedPeople(Context context) {
        preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @Override
    public String load() {
        return preferences.getString(LIST, null);
    }

    @Override
    public void save(String text) {
        preferences.edit().putString(LIST, text).apply();
    }
}
