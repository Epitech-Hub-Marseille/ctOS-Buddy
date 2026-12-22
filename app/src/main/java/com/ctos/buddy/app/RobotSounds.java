package com.ctos.buddy.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.sound.Effect;
import com.ctos.buddy.link.sound.LoudnessCap;
import com.ctos.buddy.link.sound.QuietTimes;
import com.ctos.buddy.link.sound.SoundMode;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.function.BooleanSupplier;

/**
 * What the robot plays on its own account: effects for buttons and modes, and the spoken
 * announcements of the server. They have a track of their own, so they never cut off the operator.
 * One at a time, and when more pile up than can still be news, the new ones are dropped.
 * Announcements are played at the full media volume, which is put back afterwards.
 */
final class RobotSounds {
    private static final String TAG = "RobotSounds";
    private static final String FILE = "sounds";
    private static final String MODE = "mode";
    private static final int MAX_WAITING = 4;
    /** The same effect twice within this is one event seen twice. */
    private static final long SAME_EFFECT_MS = 1_500;
    private static final long TAIL_MS = 100;
    private static RobotSounds instance;

    private final SharedPreferences preferences;
    private final AudioManager audio;
    private final BlockingQueue<Sound> waiting = new ArrayBlockingQueue<>(MAX_WAITING);
    private final QuietTimes quiet = new QuietTimes();
    private volatile AudioTrack playing;
    /** True while the speaker belongs to a phone call. */
    private volatile BooleanSupplier isSpeakerTaken = () -> false;

    private static final class Sound {
        final byte[] pcm;
        final boolean isAnnouncement;

        Sound(byte[] pcm, boolean isAnnouncement) {
            this.pcm = pcm;
            this.isAnnouncement = isAnnouncement;
        }
    }

    static synchronized RobotSounds get(Context context) {
        if (instance == null) {
            instance = new RobotSounds(context.getApplicationContext());
        }
        return instance;
    }

    private RobotSounds(Context context) {
        preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        Thread player = new Thread(this::playQueue, "robot-sounds");
        player.setDaemon(true);
        player.start();
    }

    void setSpeakerTaken(BooleanSupplier isTaken) {
        isSpeakerTaken = isTaken;
    }

    SoundMode mode() {
        SoundMode saved = SoundMode.of(preferences.getString(MODE, SoundMode.ALL.word));
        return saved != null ? saved : SoundMode.ALL;
    }

    void setMode(SoundMode mode) {
        preferences.edit().putString(MODE, mode.word).apply();
        if (!mode.playsEffects()) {
            silence();
        }
    }

    void play(Effect effect) {
        if (effect == Effect.CLICK || effect == Effect.KEY || quiet.allows(effect.name(), SAME_EFFECT_MS, SystemClock.elapsedRealtime())) {
            queue(effect, mode().playsEffects());
        }
    }

    /** For things that come and go often: silent unless this occasion paused for the quiet time. */
    void play(Effect effect, String occasion, long quietMs) {
        if (quiet.allows(occasion, quietMs, SystemClock.elapsedRealtime())) {
            play(effect);
        }
    }

    void announce(byte[] pcm) {
        if (mode().playsAnnouncements() && !isSpeakerTaken.getAsBoolean() && !waiting.offer(new Sound(pcm, true))) {
            Log.i(TAG, "an announcement was dropped, too many were waiting");
        }
    }

    /** Cuts off what plays and forgets what waits. */
    void silence() {
        waiting.clear();
        AudioTrack current = playing;
        if (current != null) {
            current.pause();
            current.flush();
        }
    }

    private void queue(Effect effect, boolean isWanted) {
        if (isWanted && !isSpeakerTaken.getAsBoolean()) {
            waiting.offer(new Sound(effect.pcm(LinkConstants.AUDIO_SAMPLE_RATE), false)); // a full queue has enough to say
        }
    }

    private void playQueue() {
        try {
            while (true) {
                Sound next = waiting.take();
                SpeakerTurn.TURN.acquire();
                try {
                    playAtItsVolume(next);
                } finally {
                    SpeakerTurn.TURN.release();
                }
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        }
    }

    private void playAtItsVolume(Sound sound) throws InterruptedException {
        if (!sound.isAnnouncement) {
            playWhole(sound.pcm);
            return;
        }
        int usual = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        try {
            setMediaVolume(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            playWhole(sound.pcm);
        } finally {
            setMediaVolume(usual);
        }
    }

    private void setMediaVolume(int volume) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        } catch (SecurityException refused) {
            Log.w(TAG, "the media volume could not be set", refused);
        }
    }

    private void playWhole(byte[] pcm) throws InterruptedException {
        AudioTrack track = null;
        try {
            track = openTrack(pcm.length);
            track.write(LoudnessCap.apply(AppPreferences.get().applyVolume(pcm)), 0, pcm.length);
            playing = track;
            track.play();
            Thread.sleep(pcm.length * 1_000L / LinkConstants.AUDIO_BYTES_PER_SECOND + TAIL_MS);
        } catch (RuntimeException error) {
            Log.w(TAG, "playback failed", error);
        } finally {
            playing = null;
            if (track != null) {
                track.release();
            }
        }
    }

    private static AudioTrack openTrack(int bytes) {
        AudioFormat format = new AudioFormat.Builder()
                .setSampleRate(LinkConstants.AUDIO_SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build();
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(bytes)
                .build();
    }
}
