package com.ctos.buddy.app;

import android.content.Context;
import android.content.SharedPreferences;
import com.ctos.buddy.link.AutoPark;

/** The automatic parking choice made in the console, kept across restarts. */
final class ParkSettings implements AutoPark.Settings {
    private static final String FILE = "parking";
    private static final String AUTOMATIC = "automatic";
    private static final String THRESHOLD = "thresholdPercent";

    private final SharedPreferences preferences;

    ParkSettings(Context context) {
        preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @Override
    public boolean isAutomatic() {
        return preferences.getBoolean(AUTOMATIC, true);
    }

    @Override
    public int thresholdPercent() {
        return preferences.getInt(THRESHOLD, AutoPark.DEFAULT_THRESHOLD_PERCENT);
    }

    @Override
    public void save(boolean isAutomatic, int thresholdPercent) {
        preferences.edit().putBoolean(AUTOMATIC, isAutomatic).putInt(THRESHOLD, thresholdPercent).apply();
    }
}
