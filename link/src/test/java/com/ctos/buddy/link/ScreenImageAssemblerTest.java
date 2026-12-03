package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class ScreenImageAssemblerTest {
    private final ScreenImageAssembler assembler = new ScreenImageAssembler();

    @Test
    void joins_the_parts_of_a_picture() {
        byte[] picture = jpeg(90);

        assertNull(assembler.add(encode(Arrays.copyOfRange(picture, 0, 45)), false));
        assertArrayEquals(picture, assembler.add(encode(Arrays.copyOfRange(picture, 45, 90)), true));
    }

    @Test
    void refuses_what_is_neither_a_jpeg_nor_a_gif() {
        assertThrows(IllegalArgumentException.class, () -> assembler.add(encode(new byte[] {1, 2, 3, 4}), true));
    }

    @Test
    void refuses_a_picture_over_the_limit_and_takes_the_next_one() {
        String half = encode(jpeg(LinkConstants.SCREEN_ANIMATION_MAX_BYTES / 2 + 10));

        assembler.add(half, false);
        assertThrows(IllegalArgumentException.class, () -> assembler.add(half, true));
        assertArrayEquals(jpeg(12), assembler.add(encode(jpeg(12)), true));
    }

    @Test
    void takes_a_gif_larger_than_a_still_picture_may_be() {
        byte[] animation = gif(LinkConstants.SCREEN_IMAGE_MAX_BYTES + 10);

        assertArrayEquals(animation, assembler.add(encode(animation), true));
    }

    @Test
    void refuses_a_jpeg_over_the_limit_of_still_pictures() {
        String large = encode(jpeg(LinkConstants.SCREEN_IMAGE_MAX_BYTES + 10));

        assertThrows(IllegalArgumentException.class, () -> assembler.add(large, true));
    }

    private static byte[] gif(int length) {
        byte[] picture = new byte[length];
        System.arraycopy("GIF89a".getBytes(StandardCharsets.US_ASCII), 0, picture, 0, 6);
        return picture;
    }

    private static byte[] jpeg(int length) {
        byte[] picture = new byte[length];
        picture[0] = (byte) 0xFF;
        picture[1] = (byte) 0xD8;
        picture[2] = (byte) 0xFF;
        return picture;
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
