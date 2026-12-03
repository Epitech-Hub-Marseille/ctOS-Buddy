package com.ctos.buddy.link;

import java.io.ByteArrayOutputStream;
import java.util.Base64;

/** Puts a picture for the screen back together from the parts of screen.image messages. */
final class ScreenImageAssembler {
    private final ByteArrayOutputStream received = new ByteArrayOutputStream();
    private boolean isTooLarge;

    /**
     * @return the whole JPEG or GIF once its last part arrived, null before that
     * @throws IllegalArgumentException when a part is not base64, or the finished picture is too large
     *         or neither a JPEG nor a GIF. The assembler is then ready for the next picture.
     */
    synchronized byte[] add(String base64Part, boolean isLast) {
        if (!isTooLarge) {
            append(base64Part);
        }
        if (!isLast) {
            return null;
        }
        byte[] picture = received.toByteArray();
        boolean wasTooLarge = isTooLarge;
        reset();
        if (wasTooLarge || isJpeg(picture) && picture.length > LinkConstants.SCREEN_IMAGE_MAX_BYTES) {
            throw new IllegalArgumentException("Picture is too large");
        }
        if (!isJpeg(picture) && !isGif(picture)) {
            throw new IllegalArgumentException("Picture is neither a JPEG nor a GIF");
        }
        return picture;
    }

    synchronized void reset() {
        received.reset();
        isTooLarge = false;
    }

    private void append(String base64Part) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Part);
        } catch (IllegalArgumentException error) {
            reset();
            throw new IllegalArgumentException("Picture part is not base64", error);
        }
        // The kind is only known once the picture is whole, so parts are held up to the larger limit.
        if (received.size() + bytes.length > LinkConstants.SCREEN_ANIMATION_MAX_BYTES) {
            isTooLarge = true;
            received.reset();
        } else {
            received.write(bytes, 0, bytes.length);
        }
    }

    private static boolean isGif(byte[] picture) {
        return picture.length > 6 && picture[0] == 'G' && picture[1] == 'I' && picture[2] == 'F' && picture[3] == '8'
                && (picture[4] == '7' || picture[4] == '9') && picture[5] == 'a';
    }

    private static boolean isJpeg(byte[] picture) {
        return picture.length > 3 && picture[0] == (byte) 0xFF && picture[1] == (byte) 0xD8 && picture[2] == (byte) 0xFF;
    }
}
