package com.ctos.buddy.app;

import java.util.concurrent.Semaphore;

/**
 * Lets one thing of the app at a time hold an audio track, because two sounds at once are suspected of
 * locking up the audio of the Buddy (decision 0016). It cannot hold back the sounds of BuddyOS.
 */
final class SpeakerTurn {
    /** Off lets sounds overlap, for trying the robot with compressed offload disabled (decision 0017). */
    static final boolean IS_QUEUED = true;
    static final Semaphore TURN = new Semaphore(IS_QUEUED ? 1 : Integer.MAX_VALUE, true);

    private SpeakerTurn() {
    }
}
