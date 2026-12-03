package com.ctos.buddy.link.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SoundsTest {
    private static final int RATE = 16_000;

    @Test
    void every_effect_is_short_audible_and_starts_and_ends_in_silence() {
        for (Effect effect : Effect.values()) {
            byte[] pcm = effect.pcm(RATE);
            int loudest = 0;
            for (int index = 0; index < pcm.length; index += 2) {
                loudest = Math.max(loudest, Math.abs((short) ((pcm[index] & 0xFF) | (pcm[index + 1] << 8))));
            }
            assertTrue(loudest > 1_000 && loudest < Short.MAX_VALUE, effect + " peaks at " + loudest);
            assertTrue(pcm.length <= RATE, effect + " lasts over half a second");
            assertEquals(0, pcm[0] | pcm[1], effect.name());
            assertEquals(0, pcm[pcm.length - 2] | pcm[pcm.length - 1], effect.name());
        }
    }

    @Test
    void what_keeps_happening_stays_silent_until_it_pauses() {
        QuietTimes quiet = new QuietTimes();

        assertTrue(quiet.allows("control", 1_000, 0));
        assertFalse(quiet.allows("control", 1_000, 800));
        assertFalse(quiet.allows("control", 1_000, 1_600));
        assertTrue(quiet.allows("control", 1_000, 2_600));
        assertTrue(quiet.allows("camera", 1_000, 2_600));
    }

    @Test
    void knows_its_modes_by_name() {
        assertFalse(SoundMode.of("effects").playsAnnouncements());
        assertTrue(SoundMode.of("effects").playsEffects());
        assertFalse(SoundMode.of("off").playsEffects());
        assertNull(SoundMode.of("loud"));
    }
}
