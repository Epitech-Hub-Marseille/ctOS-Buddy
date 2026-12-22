package com.ctos.buddy.link.sound;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LoudnessCapTest {
    @Test
    void turns_down_sustained_loud_sound() {
        byte[] capped = LoudnessCap.apply(square(30_000, 1_000));

        assertTrue(loudest(capped) <= level(LoudnessCap.MAX_AVERAGE_DB), "reaches " + loudest(capped));
    }

    @Test
    void lets_a_short_burst_be_louder_than_what_may_be_sustained() {
        byte[] pcm = new byte[LoudnessCap.LONG_WINDOW_SAMPLES * 2];
        byte[] burst = square(30_000, LoudnessCap.WINDOW_SAMPLES);
        System.arraycopy(burst, 0, pcm, 0, burst.length);

        int reached = loudest(LoudnessCap.apply(pcm));

        assertTrue(reached > level(LoudnessCap.MAX_AVERAGE_DB), "reaches only " + reached);
        assertTrue(reached <= level(LoudnessCap.MAX_BURST_DB), "reaches " + reached);
    }

    @Test
    void turns_down_a_lone_peak() {
        byte[] pcm = square(100, LoudnessCap.WINDOW_SAMPLES);
        pcm[0] = (byte) 0xFF;
        pcm[1] = 0x7F;

        byte[] capped = LoudnessCap.apply(pcm);

        assertTrue(loudest(capped) <= level(LoudnessCap.MAX_PEAK_DB), "reaches " + loudest(capped));
    }

    @Test
    void leaves_quiet_sound_and_silence_untouched() {
        byte[] quiet = square(3_000, 1_000);
        byte[] silence = new byte[1_000];

        assertArrayEquals(quiet, LoudnessCap.apply(quiet));
        assertArrayEquals(silence, LoudnessCap.apply(silence));
    }

    private static double level(double decibels) {
        return 32_768 * Math.pow(10, decibels / 20);
    }

    private static byte[] square(int height, int sampleCount) {
        byte[] pcm = new byte[sampleCount * 2];
        for (int index = 0; index < sampleCount; index++) {
            int sample = index % 2 == 0 ? height : -height;
            pcm[2 * index] = (byte) sample;
            pcm[2 * index + 1] = (byte) (sample >> 8);
        }
        return pcm;
    }

    private static int loudest(byte[] pcm) {
        int loudest = 0;
        for (int index = 0; index < pcm.length; index += 2) {
            loudest = Math.max(loudest, Math.abs((short) ((pcm[index] & 0xFF) | (pcm[index + 1] << 8))));
        }
        return loudest;
    }
}
