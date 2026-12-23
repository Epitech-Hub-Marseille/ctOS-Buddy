package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.PlaybackQueue;
import com.ctos.buddy.link.sound.LoudnessCap;

/** Plays the operator's speech and sound clips on the robot speaker, on a thread of its own. */
final class Speaker {
    private static final String TAG = "Speaker";
    private static final long IDLE_WAIT_MS = 500;
    private static final long REOPEN_DELAY_MS = 500;
    /** Speech after this much silence counts as a new utterance, worth one line in the activity log. */
    private static final long UTTERANCE_GAP_MS = 2_000;

    private final PlaybackQueue queue = new PlaybackQueue();
    private Thread worker;
    private long lastSpeechAt;

    /** Returns true when this starts a new utterance. */
    synchronized boolean say(byte[] pcm) {
        long now = SystemClock.elapsedRealtime();
        boolean isNewUtterance = now - lastSpeechAt > UTTERANCE_GAP_MS;
        lastSpeechAt = now;
        queue.addSpeech(pcm);
        ensureWorker();
        return isNewUtterance;
    }

    synchronized void play(byte[] clip) {
        queue.playClip(clip);
        ensureWorker();
    }

    void stop() {
        queue.clear();
    }

    synchronized void close() {
        queue.clear();
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    private void ensureWorker() {
        if (worker == null || !worker.isAlive()) {
            worker = new Thread(this::playQueue, "speaker");
            worker.setDaemon(true);
            worker.start();
        }
    }

    /** The track only lives while there is sound, so that the turn is free for the other sounds in between. */
    private void playQueue() {
        AudioTrack track = null;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                byte[] piece = queue.take(IDLE_WAIT_MS);
                if (piece == null) {
                    if (track != null) {
                        closeTrack(track);
                        track = null;
                    }
                    continue;
                }
                if (track == null) {
                    track = openTrackOnOurTurn();
                }
                // A dead track (the audio server restarted, say) does not throw: write only returns an error code.
                // Ignoring it left the speaker silent until the app was restarted. The failed piece is dropped.
                int result = track.write(LoudnessCap.apply(AppPreferences.get().applyVolume(piece)), 0, piece.length);
                if (result < 0) {
                    Log.w(TAG, "write failed with code " + result + ", opening a new track");
                    closeTrack(track);
                    track = null;
                    // The audio server may need a moment to come back.
                    Thread.sleep(REOPEN_DELAY_MS);
                }
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            Log.w(TAG, "playback failed", error);
            LinkStatusStore.get().addEvent(Words.of(R.string.event_speaker_failed, error.getMessage()));
        } finally {
            if (track != null) {
                closeTrack(track);
            }
        }
    }

    private static AudioTrack openTrackOnOurTurn() throws InterruptedException {
        SpeakerTurn.TURN.acquire();
        try {
            return startTrack();
        } catch (RuntimeException error) {
            SpeakerTurn.TURN.release();
            throw error;
        }
    }

    private static void closeTrack(AudioTrack track) {
        track.release();
        SpeakerTurn.TURN.release();
    }

    private static AudioTrack startTrack() {
        AudioTrack track = openTrack();
        track.play();
        return track;
    }

    private static AudioTrack openTrack() {
        AudioFormat format = new AudioFormat.Builder()
                .setSampleRate(LinkConstants.AUDIO_SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build();
        int smallest = AudioTrack.getMinBufferSize(LinkConstants.AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(format)
                // A short buffer keeps speech close to live.
                .setBufferSizeInBytes(Math.max(smallest, 2 * LinkConstants.AUDIO_PIECE_BYTES))
                .build();
    }
}
