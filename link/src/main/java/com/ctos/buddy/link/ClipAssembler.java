package com.ctos.buddy.link;

import java.io.ByteArrayOutputStream;
import java.util.Base64;

/** Puts a sound clip back together from the parts of audio.clip messages. */
final class ClipAssembler {
    private final ByteArrayOutputStream received = new ByteArrayOutputStream();
    private boolean isTooLong;

    /**
     * @return the whole clip once its last part arrived, null before that
     * @throws IllegalArgumentException when a part is not base64 or the finished clip is too long.
     *         The assembler is then ready for the next clip.
     */
    synchronized byte[] add(String base64Part, boolean isLast) {
        if (!isTooLong) {
            append(base64Part);
        }
        if (!isLast) {
            return null;
        }
        byte[] clip = received.toByteArray();
        boolean wasTooLong = isTooLong;
        reset();
        if (wasTooLong) {
            throw new IllegalArgumentException("Sound is longer than " + LinkConstants.AUDIO_MAX_CLIP_SECONDS + " seconds");
        }
        return clip;
    }

    synchronized void reset() {
        received.reset();
        isTooLong = false;
    }

    private void append(String base64Part) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Part);
        } catch (IllegalArgumentException error) {
            reset();
            throw new IllegalArgumentException("Sound part is not base64", error);
        }
        if (received.size() + bytes.length > LinkConstants.AUDIO_MAX_CLIP_BYTES) {
            isTooLong = true;
            received.reset();
        } else {
            received.write(bytes, 0, bytes.length);
        }
    }
}
