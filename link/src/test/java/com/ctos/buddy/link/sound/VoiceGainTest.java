package com.ctos.buddy.link.sound;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VoiceGainTest {
    private static final int PIECE_SAMPLES = 160;

    /** A sine of the given amplitude, as a fraction of full scale. */
    private static byte[] tone(double amplitude) {
        byte[] pcm = new byte[PIECE_SAMPLES * 2];
        for (int index = 0; index < PIECE_SAMPLES; index++) {
            int sample = (int) (amplitude * 32_768 * Math.sin(2 * Math.PI * 5 * index / PIECE_SAMPLES));
            pcm[2 * index] = (byte) sample;
            pcm[2 * index + 1] = (byte) (sample >> 8);
        }
        return pcm;
    }

    private static int peak(byte[] pcm) {
        int peak = 0;
        for (int index = 0; index < pcm.length / 2; index++) {
            peak = Math.max(peak, Math.abs((short) ((pcm[2 * index] & 0xFF) | (pcm[2 * index + 1] << 8))));
        }
        return peak;
    }

    @Test
    void brings_a_quiet_voice_up_towards_the_target() {
        VoiceGain gain = new VoiceGain(0.12, 8);
        byte[] last = null;
        for (int piece = 0; piece < 60; piece++) {
            last = gain.apply(tone(0.03));
        }
        double loudness = LevelTrace.loudness(last);
        assertTrue(loudness > 0.10 && loudness < 0.14, "loudness " + loudness);
    }

    @Test
    void never_raises_beyond_the_maximum() {
        VoiceGain gain = new VoiceGain(0.12, 4);
        byte[] last = null;
        for (int piece = 0; piece < 100; piece++) {
            last = gain.apply(tone(0.005));
        }
        assertEquals(0.005 / Math.sqrt(2) * 4, LevelTrace.loudness(last), 0.0005);
    }

    @Test
    void falls_at_once_when_the_voice_gets_loud_and_never_clips() {
        VoiceGain gain = new VoiceGain(0.12, 10);
        for (int piece = 0; piece < 60; piece++) {
            gain.apply(tone(0.01));
        }
        byte[] loud = gain.apply(tone(0.8));
        assertTrue(peak(loud) <= 30_000, "peak " + peak(loud));
        assertTrue(LevelTrace.loudness(loud) < 0.6);
    }

    @Test
    void leaves_silence_and_hiss_as_they_are() {
        VoiceGain gain = new VoiceGain(0.12, 10);
        byte[] hiss = tone(0.001);
        assertArrayEquals(hiss, gain.apply(hiss));
        byte[] silence = new byte[PIECE_SAMPLES * 2];
        assertArrayEquals(silence, gain.apply(silence));
    }

    @Test
    void starts_every_call_without_gain() {
        VoiceGain gain = new VoiceGain(0.12, 8);
        int settled = 0;
        for (int piece = 0; piece < 60; piece++) {
            settled = peak(gain.apply(tone(0.02)));
        }
        gain.reset();
        int first = peak(gain.apply(tone(0.02)));
        assertTrue(first < settled / 2, "first " + first + ", settled " + settled);
    }

    @Test
    void follows_a_lower_maximum_at_once() {
        VoiceGain gain = new VoiceGain(0.12, 8);
        for (int piece = 0; piece < 60; piece++) {
            gain.apply(tone(0.01));
        }
        gain.setMaxGain(1);
        byte[] quiet = tone(0.01);
        assertArrayEquals(quiet, gain.apply(quiet));
    }
}
