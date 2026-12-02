package com.ctos.buddy.app;

import android.graphics.Bitmap;
import android.util.Base64;
import com.ctos.buddy.link.LinkConstants;
import java.io.ByteArrayOutputStream;

/**
 * Shrinks a camera frame until its JPEG fits in one video.frame. The Buddy wide angle camera gives
 * 1024x768, far above the limit of the contract, so the picture is scaled down first and the JPEG
 * quality is lowered step by step only if that is not enough.
 */
final class FrameEncoder {
    private static final int[] QUALITY_STEPS = {55, 40, 28, 18};

    private FrameEncoder() {
    }

    /** Base64 JPEG, or null when even the lowest quality does not fit and the frame must be skipped. */
    static String encode(Bitmap source) {
        Bitmap scaled = Bitmap.createScaledBitmap(source, LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT, true);
        try {
            for (int quality : QUALITY_STEPS) {
                ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, jpeg);
                if (jpeg.size() <= LinkConstants.VIDEO_MAX_JPEG_BYTES) {
                    return Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
                }
            }
            return null;
        } finally {
            if (scaled != source) {
                scaled.recycle();
            }
        }
    }
}
