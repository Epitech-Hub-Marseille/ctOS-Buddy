package com.ctos.buddy.link.sound;

/** How much the robot may be heard on its own account. The operator's speech and clips are not affected. */
public enum SoundMode {
    /** Spoken announcements and effects. */
    ALL("all"),
    EFFECTS("effects"),
    OFF("off");

    public final String word;

    SoundMode(String word) {
        this.word = word;
    }

    public boolean playsAnnouncements() {
        return this == ALL;
    }

    public boolean playsEffects() {
        return this != OFF;
    }

    /** The mode of this word, or null. */
    public static SoundMode of(String word) {
        for (SoundMode mode : values()) {
            if (mode.word.equals(word)) {
                return mode;
            }
        }
        return null;
    }
}
