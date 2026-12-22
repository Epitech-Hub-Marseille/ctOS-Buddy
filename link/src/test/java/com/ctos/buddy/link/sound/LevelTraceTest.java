package com.ctos.buddy.link.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LevelTraceTest {
    @Test
    void keeps_the_loudest_piece_of_each_point_and_moves_on_with_every_tick() {
        LevelTrace trace = new LevelTrace();
        trace.add(0.1);
        trace.add(0.3);
        trace.tick();
        trace.add(0.2);
        trace.tick();

        double[] points = trace.snapshot();
        assertEquals(LevelTrace.POINTS, points.length);
        assertEquals(0.3, points[LevelTrace.POINTS - 2], 0);
        assertEquals(0.2, points[LevelTrace.POINTS - 1], 0);
    }

    @Test
    void draws_silence_as_a_flat_line_even_when_no_sound_arrives() {
        LevelTrace trace = new LevelTrace();
        trace.add(0.5);
        trace.tick();
        for (int tick = 0; tick < LevelTrace.POINTS; tick++) {
            trace.tick();
        }
        for (double point : trace.snapshot()) {
            assertEquals(0, point, 0);
        }
    }

    @Test
    void measures_loudness_as_a_fraction_of_full_scale() {
        byte[] constant = new byte[320];
        for (int index = 0; index < 160; index++) {
            constant[2 * index + 1] = 0x20; // 8192, a quarter of full scale
        }
        assertEquals(0.25, LevelTrace.loudness(constant), 0.001);
        assertEquals(0, LevelTrace.loudness(new byte[0]), 0);
    }
}
