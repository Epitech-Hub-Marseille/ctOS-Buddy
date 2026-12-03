package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class AudioTest {
    private static final int SECOND = LinkConstants.AUDIO_BYTES_PER_SECOND;

    @Test
    void joins_the_parts_of_a_clip() {
        ClipAssembler assembler = new ClipAssembler();
        assertNull(assembler.add(encode(new byte[] {1, 2, 3}), false));
        assertArrayEquals(new byte[] {1, 2, 3, 4}, assembler.add(encode(new byte[] {4}), true));
    }

    @Test
    void refuses_a_clip_over_the_announced_length_and_accepts_the_next() {
        ClipAssembler assembler = new ClipAssembler();
        assembler.add(encode(new byte[LinkConstants.AUDIO_MAX_CLIP_BYTES]), false);
        assertThrows(IllegalArgumentException.class, () -> assembler.add(encode(new byte[2]), true));
        assertArrayEquals(new byte[] {9, 9}, assembler.add(encode(new byte[] {9, 9}), true));
    }

    @Test
    void drops_the_oldest_speech_when_it_piles_up() throws InterruptedException {
        PlaybackQueue queue = new PlaybackQueue();
        for (byte number = 1; number <= 8; number++) {
            byte[] piece = new byte[LinkConstants.AUDIO_PIECE_BYTES];
            piece[0] = number;
            queue.addSpeech(piece);
        }
        // Half a second holds five pieces of 100 ms.
        assertEquals(4, queue.take(0)[0]);
    }

    @Test
    void plays_a_whole_clip_in_pieces_and_lets_speech_cut_it_off() throws InterruptedException {
        PlaybackQueue queue = new PlaybackQueue();
        queue.playClip(new byte[2 * SECOND]);
        assertEquals(LinkConstants.AUDIO_PIECE_BYTES, queue.take(0).length);
        queue.addSpeech(new byte[] {7, 7});
        assertArrayEquals(new byte[] {7, 7}, queue.take(0));
        assertNull(queue.take(1));
    }

    @Test
    void clear_silences_the_queue() throws InterruptedException {
        PlaybackQueue queue = new PlaybackQueue();
        queue.playClip(new byte[SECOND]);
        queue.clear();
        assertNull(queue.take(1));
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
