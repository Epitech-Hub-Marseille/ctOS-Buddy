package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
    void refuses_what_is_not_a_jpeg() {
        assertThrows(IllegalArgumentException.class, () -> assembler.add(encode(new byte[] {1, 2, 3, 4}), true));
    }

    @Test
    void refuses_a_picture_over_the_limit_and_takes_the_next_one() {
        String half = encode(jpeg(LinkConstants.SCREEN_IMAGE_MAX_BYTES / 2 + 10));

        assembler.add(half, false);
        assertThrows(IllegalArgumentException.class, () -> assembler.add(half, true));
        assertArrayEquals(jpeg(12), assembler.add(encode(jpeg(12)), true));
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
