package com.ctos.buddy.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What a person sets on the robot itself: the volume, the standby delay and how far the call audio is
 * raised. Kept in the preferences of the app, so it survives a restart. The volume is open to anybody
 * at the robot, the rest sits behind a maintenance code (decision 0022).
 */
final class AppPreferences {
    /** How far the voices of a call are raised: the most for the caller and for the microphone. */
    enum CallGain {
        OFF(1, 1), NORMAL(6, 10), HIGH(10, 16);

        final double heard;
        final double sent;

        CallGain(double heard, double sent) {
            this.heard = heard;
            this.sent = sent;
        }
    }

    static final int[] STANDBY_MINUTES = {1, 2, 5, 10};
    static final int DEFAULT_VOLUME_PERCENT = 70;

    private static final String FILE = "ctos_preferences";
    private static final String VOLUME = "volume_percent";
    private static final String STANDBY = "standby_minutes";
    private static final String CALL_GAIN = "call_gain";
    private static final String CALL_VOLUME = "call_volume_percent";
    private static AppPreferences instance;

    private final SharedPreferences preferences;

    static synchronized void init(Context context) {
        if (instance == null) {
            instance = new AppPreferences(context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE));
        }
    }

    static synchronized AppPreferences get() {
        if (instance == null) {
            throw new IllegalStateException("AppPreferences.init was not called by the application class");
        }
        return instance;
    }

    private AppPreferences(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    int volumePercent() {
        return Math.max(0, Math.min(100, preferences.getInt(VOLUME, DEFAULT_VOLUME_PERCENT)));
    }

    void setVolumePercent(int percent) {
        preferences.edit().putInt(VOLUME, Math.max(0, Math.min(100, percent))).apply();
    }

    /**
     * What the volume does to the sound the robot plays, before the loudness cap has the last word.
     * The default (70 %) leaves it as it was, 100 % is twice the amplitude, 35 % a quarter.
     */
    static double volumeFactor(int percent) {
        double relative = percent / (double) DEFAULT_VOLUME_PERCENT;
        return relative * relative;
    }

    /** The volume of the voice of a call, on top of the volume of the robot. Moved on the call page. */
    int callVolumePercent() {
        return Math.max(0, Math.min(100, preferences.getInt(CALL_VOLUME, DEFAULT_VOLUME_PERCENT)));
    }

    void setCallVolumePercent(int percent) {
        preferences.edit().putInt(CALL_VOLUME, Math.max(0, Math.min(100, percent))).apply();
    }

    private volatile boolean isEmergency;

    /** During an emergency the volume of the robot cannot go below its normal level: it has to be heard. */
    void setEmergency(boolean isOn) {
        isEmergency = isOn;
    }

    /** 16 bit little endian mono PCM, in the volume the person chose. */
    byte[] applyVolume(byte[] pcm) {
        double factor = volumeFactor(volumePercent());
        return scale(pcm, isEmergency ? Math.max(1, factor) : factor);
    }

    /** The voice of the other side of a call, in the volume of the call page. */
    byte[] applyCallVolume(byte[] pcm) {
        return scale(pcm, volumeFactor(callVolumePercent()));
    }

    private static byte[] scale(byte[] pcm, double factor) {
        if (Math.abs(factor - 1) < 0.001) {
            return pcm;
        }
        byte[] scaled = new byte[pcm.length];
        for (int index = 0; index + 1 < pcm.length; index += 2) {
            int sample = (int) Math.round(((short) ((pcm[index] & 0xFF) | (pcm[index + 1] << 8))) * factor);
            sample = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
            scaled[index] = (byte) sample;
            scaled[index + 1] = (byte) (sample >> 8);
        }
        return scaled;
    }

    int standbyMinutes() {
        int saved = preferences.getInt(STANDBY, STANDBY_MINUTES[0]);
        for (int allowed : STANDBY_MINUTES) {
            if (allowed == saved) {
                return saved;
            }
        }
        return STANDBY_MINUTES[0];
    }

    void setStandbyMinutes(int minutes) {
        preferences.edit().putInt(STANDBY, minutes).apply();
    }

    CallGain callGain() {
        try {
            return CallGain.valueOf(preferences.getString(CALL_GAIN, CallGain.NORMAL.name()));
        } catch (IllegalArgumentException unknown) {
            return CallGain.NORMAL;
        }
    }

    void setCallGain(CallGain gain) {
        preferences.edit().putString(CALL_GAIN, gain.name()).apply();
    }
}
