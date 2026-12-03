package com.ctos.buddy.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The microphone during a phone call: 8 kHz, in pieces of 20 ms. Nothing is stored. */
final class CallMicrophone {
    private static final String TAG = "CallMicrophone";
    private static final int TELEPHONE_RATE = 8_000;
    private static final int PIECE_BYTES = TELEPHONE_RATE / 50 * 2;
    private static final int RECORD_BUFFER_BYTES = TELEPHONE_RATE;
    /** The video microphone needs a moment to let go, Android 9 allows one recording at a time. */
    private static final long RETRY_MS = 200;

    private final Consumer<byte[]> sound;
    private final BooleanSupplier mayRecord;
    private final Runnable refused;
    private final Thread worker = new Thread(this::run, "call-microphone");

    /** @param refused called when recording is no longer allowed, for example when the app is paused */
    CallMicrophone(Consumer<byte[]> sound, BooleanSupplier mayRecord, Runnable refused) {
        this.sound = sound;
        this.mayRecord = mayRecord;
        this.refused = refused;
        worker.setDaemon(true);
    }

    void start() {
        worker.start();
    }

    void stop() {
        worker.interrupt();
    }

    private void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                if (!mayRecord.getAsBoolean()) {
                    refused.run();
                    return;
                }
                record();
                Thread.sleep(RETRY_MS);
            }
        } catch (InterruptedException callOver) {
            Thread.currentThread().interrupt();
        }
    }

    private void record() {
        AudioRecord recorder = null;
        try {
            // VOICE_COMMUNICATION asks Android to cancel the echo of the speaker where it can.
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, TELEPHONE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, RECORD_BUFFER_BYTES);
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                return;
            }
            recorder.startRecording();
            if (recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                LinkStatusStore.get().setCallMicrophoneActive(true);
                send(recorder);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "recording failed", error);
        } finally {
            LinkStatusStore.get().setCallMicrophoneActive(false);
            if (recorder != null) {
                recorder.release();
            }
        }
    }

    private void send(AudioRecord recorder) {
        byte[] piece = new byte[PIECE_BYTES];
        while (!Thread.currentThread().isInterrupted() && mayRecord.getAsBoolean()) {
            int read = recorder.read(piece, 0, piece.length);
            if (read <= 0) {
                return;
            }
            sound.accept(Arrays.copyOf(piece, read));
        }
    }
}
