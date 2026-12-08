package com.ctos.buddy.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.link.DeviceLinkClient;
import com.ctos.buddy.link.Holds;
import com.ctos.buddy.link.LinkConstants;
import java.util.Arrays;
import java.util.Locale;

/**
 * Sends what the microphone hears while someone watches the camera. It records only while the app is
 * on screen, so the microphone indicator is visible whenever the microphone is open. Nothing is stored.
 */
final class MicrophoneStreamer {
    private static final String TAG = "MicrophoneStreamer";
    private static final long RETRY_MS = 2_000;
    private static final long STATS_INTERVAL_MS = 10_000;
    /** Room for half a second, so a busy moment does not lose sound. */
    private static final int RECORD_BUFFER_BYTES = LinkConstants.AUDIO_BYTES_PER_SECOND / 2;

    private final DeviceLinkClient client;
    private final Holds holds = new Holds();
    private Thread worker;

    MicrophoneStreamer(DeviceLinkClient client) {
        this.client = client;
    }

    synchronized void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::stream, "microphone-streamer");
        worker.setDaemon(true);
        worker.start();
    }

    synchronized void stop() {
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    /** While held the microphone stays closed, a requested stream resumes afterwards. */
    void hold(Holds.Reason reason, boolean isHeld) {
        holds.set(reason, isHeld);
    }

    private void stream() {
        boolean hasReportedFailure = false;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                String problem = canRecord() ? recordUntilDone() : null;
                if (problem != null && !hasReportedFailure) {
                    LinkStatusStore.get().addEvent(problem);
                    hasReportedFailure = true;
                }
                Thread.sleep(RETRY_MS);
            }
        } catch (InterruptedException stopRequested) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean canRecord() {
        return !holds.isHeld() && RobotHost.current() != null;
    }

    /** Records until stopped, held or broken. Returns what went wrong, or null. */
    private String recordUntilDone() {
        AudioRecord recorder = null;
        try {
            recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, LinkConstants.AUDIO_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, RECORD_BUFFER_BYTES);
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                return "Microphone unavailable";
            }
            recorder.startRecording();
            // startRecording does not throw when Android refuses, for example while another program
            // has the microphone. Reading then returns nothing at once, over and over.
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                return "Microphone unavailable";
            }
            LinkStatusStore.get().setMicrophoneActive(true);
            return send(recorder);
        } catch (RuntimeException error) {
            // Covers a missing permission and a microphone held by another program.
            Log.w(TAG, "recording failed", error);
            return "Microphone failed: " + error.getMessage();
        } finally {
            LinkStatusStore.get().setMicrophoneActive(false);
            if (recorder != null) {
                recorder.release();
            }
        }
    }

    private String send(AudioRecord recorder) {
        byte[] piece = new byte[LinkConstants.AUDIO_PIECE_BYTES];
        LevelLog level = new LevelLog();
        while (!Thread.currentThread().isInterrupted() && canRecord()) {
            int read = recorder.read(piece, 0, piece.length);
            if (read <= 0) { // a blocking read only returns nothing when recording has stopped
                return "Microphone failed with code " + read;
            }
            byte[] heard = Arrays.copyOf(piece, read);
            client.sendAudio(heard);
            level.add(heard);
        }
        return null;
    }

    /** Logs the loudest sample now and then: a muted or borrowed microphone reads as all zeroes. */
    private static final class LevelLog {
        private long since = SystemClock.elapsedRealtime();
        private int peak;

        void add(byte[] pcm) {
            for (int index = 0; index + 1 < pcm.length; index += 2) {
                short sample = (short) ((pcm[index] & 0xFF) | (pcm[index + 1] << 8));
                peak = Math.max(peak, Math.abs((int) sample));
            }
            if (SystemClock.elapsedRealtime() - since >= STATS_INTERVAL_MS) {
                Log.i(TAG, String.format(Locale.ROOT, "microphone: peak %d of 32767", peak));
                since = SystemClock.elapsedRealtime();
                peak = 0;
            }
        }
    }
}
