package com.ctos.buddy.app;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.R;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.sound.Designs;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The sound of the emergencies (decision 0028), always in the same order: the chime, the announcement, then the
 * alarm. The server puts the chime it was set to (decision 0029) in front of its announcement. Only when no
 * announcement comes, because the voice service is down, the robot plays the critical chime of the campus itself. The AI network shutdown plays its alarm for thirty seconds
 * and then goes quiet, the message stays on the screen. The lockdown plays its alarm for as long as it lasts.
 */
final class EmergencyAlarm {
    static final int SHUTDOWN_SECONDS = 30;
    private static final int NOTICE_SECONDS = 2;
    /** Two cells of the lockdown alarm, which ends on a rest, so starting the next piece 100 ms early is not heard. */
    private static final int BED_SECONDS = 8;
    private static final long BED_REPEAT_MS = BED_SECONDS * 1_000L - 100;
    /** The announcement is made by the server and may be late. Without one after this long, the alarm starts. */
    private static final long ANNOUNCEMENT_GRACE_MS = 6_000;
    /** The chime of the robot is brought to this average level (a fraction of full scale), and its peaks are bent. */
    private static final double CHIME_LEVEL = 0.28;
    private static final long SETTLE_MS = 600;
    private static final int WAV_HEADER_BYTES = 44;
    private static final int CHIME_RATE = 22_050;
    private static final String TAG = "EmergencyAlarm";

    /** The lights of the body: red on, or all dark. Called from the thread of the alarm. */
    interface Lights {
        void set(boolean isRed);

        /** The emergency is over: back to the usual colour. */
        void release();
    }

    /**
     * The beat of the lockdown alarm (Designs.lockdownBed): three hard pulses, then the growl, in a cell of two
     * seconds. The lights go red and dark with them. Milliseconds from the start of the cell, then on or off.
     */
    private static final int[][] BEAT = {{0, 1}, {130, 0}, {190, 1}, {320, 0}, {380, 1}, {510, 0}, {700, 1}, {1700, 0}};
    private static final long BEAT_CELL_MS = 2_000;

    private final Context context;
    private final Speaker speaker;
    private final Lights lights;
    private Thread running;
    private String kind = "none";
    private byte[] chime;
    /** When the speaker is expected to be free: after the chime, then after each announcement. */
    private volatile long speakerFreeAt;
    private volatile boolean hasHeardAnnouncement;
    private volatile long giveUpAt;
    /** The critical chime of the robot stands in for a missing announcement only when an emergency starts, not for the warning. */
    private volatile boolean hasOwnChime;

    EmergencyAlarm(Context context, Speaker speaker, Lights lights) {
        this.context = context;
        this.speaker = speaker;
        this.lights = lights;
    }

    /** Follows the state of the server. The same state again does not start the sound again. */
    synchronized void follow(String newKind) {
        if (newKind.equals(kind)) {
            return;
        }
        kind = newKind;
        stopRunning();
        speaker.stop();
        AppPreferences.get().setEmergency(!"none".equals(newKind));
        if ("none".equals(newKind)) {
            lights.release();
        }
        if ("ai-shutdown".equals(newKind)) {
            start(() -> speaker.play(Designs.shutdownAlarm(LinkConstants.AUDIO_SAMPLE_RATE, SHUTDOWN_SECONDS)), false, true);
        } else if ("lockdown".equals(newKind)) {
            start(null, true, true);
        }
    }

    /** Somebody is about to enter a code: the warning chime, the announcement and two seconds of alarm. */
    synchronized void notice(String ignoredKind) {
        if (!"none".equals(kind)) {
            return;
        }
        stopRunning();
        AppPreferences.get().setEmergency(true);
        start(() -> {
            speaker.play(Designs.emergencyNotice(LinkConstants.AUDIO_SAMPLE_RATE));
            try {
                Thread.sleep(NOTICE_SECONDS * 1_000L + 1_000);
            } catch (InterruptedException ended) {
                Thread.currentThread().interrupt();
                return;
            }
            AppPreferences.get().setEmergency(false);
        }, false, false);
    }

    /** An announcement of the server arrived and takes this long: the alarm waits for it to end. */
    void announced(long durationMs) {
        long now = SystemClock.elapsedRealtime();
        speakerFreeAt = Math.max(now, speakerFreeAt) + durationMs + SETTLE_MS;
        hasHeardAnnouncement = true;
    }

    private void stopRunning() {
        if (running != null) {
            running.interrupt();
            running = null;
        }
    }

    private void start(Runnable alarm, boolean isLoop, boolean hasOwnChime) {
        this.hasOwnChime = hasOwnChime;
        hasHeardAnnouncement = false;
        speakerFreeAt = 0;
        giveUpAt = SystemClock.elapsedRealtime() + ANNOUNCEMENT_GRACE_MS;
        running = new Thread(() -> sequence(alarm, isLoop), "emergency-alarm");
        running.setDaemon(true);
        running.start();
    }

    private void sequence(Runnable alarm, boolean isLoop) {
        try {
            // The announcement brings its chime and plays on its own: the speaker takes one sound at a time.
            while (SystemClock.elapsedRealtime() < (hasHeardAnnouncement ? speakerFreeAt : giveUpAt)) {
                Thread.sleep(100);
            }
            if (!hasHeardAnnouncement && hasOwnChime) {
                byte[] sound = chime();
                speaker.play(sound);
                Thread.sleep(sound.length * 1_000L / LinkConstants.AUDIO_BYTES_PER_SECOND + SETTLE_MS);
            }
            if (isLoop) {
                byte[] bed = Designs.lockdownBed(LinkConstants.AUDIO_SAMPLE_RATE, BED_SECONDS);
                while (!Thread.currentThread().isInterrupted()) {
                    long start = SystemClock.elapsedRealtime();
                    speaker.play(bed);
                    // The lights follow the beat of the alarm, cell after cell, and then the next piece starts.
                    for (long cell = 0; cell + BEAT_CELL_MS <= BED_SECONDS * 1_000L; cell += BEAT_CELL_MS) {
                        for (int[] beat : BEAT) {
                            sleepUntil(start + cell + beat[0]);
                            lights.set(beat[1] == 1);
                        }
                    }
                    sleepUntil(start + BED_REPEAT_MS);
                }
            } else if (alarm != null) {
                alarm.run();
            }
        } catch (InterruptedException ended) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleepUntil(long elapsedRealtimeMs) throws InterruptedException {
        long wait = elapsedRealtimeMs - SystemClock.elapsedRealtime();
        if (wait > 0) {
            Thread.sleep(wait);
        }
    }

    /** The critical chime of the SmartCampus announcements (a recording of 22.05 kHz), at the rate of the speaker. */
    private byte[] chime() {
        if (chime == null) {
            chime = loadChime();
        }
        return chime;
    }

    private byte[] loadChime() {
        try (InputStream in = context.getResources().openRawResource(R.raw.campus_critical)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buffer = new byte[8_192];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                all.write(buffer, 0, read);
            }
            byte[] wav = all.toByteArray();
            int samples = (wav.length - WAV_HEADER_BYTES) / 2;
            int outSamples = (int) ((long) samples * LinkConstants.AUDIO_SAMPLE_RATE / CHIME_RATE);
            short[] resampled = new short[outSamples];
            double energy = 0;
            for (int index = 0; index < outSamples; index++) {
                double position = index * (double) CHIME_RATE / LinkConstants.AUDIO_SAMPLE_RATE;
                int first = (int) position;
                double fraction = position - first;
                int a = sample(wav, first);
                int b = sample(wav, Math.min(first + 1, samples - 1));
                double value = a * (1 - fraction) + b * fraction;
                resampled[index] = (short) value;
                energy += value * value;
            }
            // The recording was quiet next to the announcements: bring it to a level, and bend what then goes over.
            double gain = CHIME_LEVEL * 32_768 / Math.max(1, Math.sqrt(energy / Math.max(1, outSamples)));
            byte[] out = new byte[outSamples * 2];
            for (int index = 0; index < outSamples; index++) {
                int value = (int) Math.round(32_000 * Math.tanh(resampled[index] * gain / 32_000));
                out[index * 2] = (byte) value;
                out[index * 2 + 1] = (byte) (value >> 8);
            }
            return out;
        } catch (IOException error) {
            Log.w(TAG, "the critical chime could not be read", error);
            return new byte[0];
        }
    }

    private static int sample(byte[] wav, int index) {
        int at = WAV_HEADER_BYTES + index * 2;
        return (short) ((wav[at] & 0xFF) | (wav[at + 1] << 8));
    }
}
