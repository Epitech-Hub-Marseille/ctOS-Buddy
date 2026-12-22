package com.ctos.buddy.app;

import com.ctos.buddy.link.sound.LevelTrace;

/** The loudness of the two voices of the running call, written by the telephone and drawn by the call page. */
final class CallVoice {
    private static final CallVoice INSTANCE = new CallVoice();

    /** What the robot sends: the person at the robot. */
    final LevelTrace ours = new LevelTrace();
    /** What the other side says. */
    final LevelTrace theirs = new LevelTrace();

    static CallVoice get() {
        return INSTANCE;
    }
}
