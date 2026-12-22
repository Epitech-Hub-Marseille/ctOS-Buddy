package com.ctos.buddy.app;

import android.content.Context;
import android.media.AudioManager;
import android.util.Log;

/**
 * The speaker of the robot is faint for a voice on the telephone, so a call plays at the full media
 * volume, which is put back when the call ends. The same is done for announcements (RobotSounds).
 * What is played still goes through the loudness cap (decision 0015), so this cannot make it louder
 * than the level that was found safe for the audio of the Buddy.
 */
final class CallVolume {
    private static final String TAG = "CallVolume";
    private static final int NOT_RAISED = -1;

    private final AudioManager audio;
    private int usual = NOT_RAISED;

    CallVolume(Context context) {
        audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    synchronized void raise() {
        if (usual != NOT_RAISED) {
            return;
        }
        try {
            usual = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
        } catch (SecurityException refused) {
            usual = NOT_RAISED;
            Log.w(TAG, "the media volume could not be raised", refused);
        }
    }

    synchronized void restore() {
        if (usual == NOT_RAISED) {
            return;
        }
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, usual, 0);
        } catch (SecurityException refused) {
            Log.w(TAG, "the media volume could not be put back", refused);
        }
        usual = NOT_RAISED;
    }
}
