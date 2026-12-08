package com.ctos.buddy.app;

import android.content.Context;
import android.content.SharedPreferences;

/** How this robot shows a recognised person, chosen in the console and kept across restarts. */
final class ProfileStyleSettings {
    private static final String FILE = "recognition";
    private static final String PROFILER = "profiler";

    private final SharedPreferences preferences;

    ProfileStyleSettings(Context context) {
        preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    boolean isProfiler() {
        return preferences.getBoolean(PROFILER, false);
    }

    void setProfiler(boolean isProfiler) {
        preferences.edit().putBoolean(PROFILER, isProfiler).apply();
    }
}
