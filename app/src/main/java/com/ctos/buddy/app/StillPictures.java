package com.ctos.buddy.app;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.media.Image;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/** Turns pictures of the camera into what the server takes. */
final class StillPictures {
    /**
     * A whole 1280x960 picture is then about 100 KB. It shares the link with the video, which drops
     * pictures once 256 KB are waiting to leave.
     */
    private static final int JPEG_QUALITY = 60;

    private StillPictures() {
    }

    /** Copies a YUV_420_888 image, whose rows may be padded and colors interleaved, into NV21. */
    static CameraFeed.Still copy(Image image) {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] nv21 = new byte[width * height * 3 / 2];
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer brightness = planes[0].getBuffer();
        for (int row = 0; row < height; row++) {
            brightness.position(row * planes[0].getRowStride());
            brightness.get(nv21, row * width, width);
        }
        ByteBuffer blue = planes[1].getBuffer();
        ByteBuffer red = planes[2].getBuffer();
        int out = width * height;
        for (int row = 0; row < height / 2; row++) {
            for (int column = 0; column < width / 2; column++) {
                int at = row * planes[1].getRowStride() + column * planes[1].getPixelStride();
                nv21[out++] = red.get(at);
                nv21[out++] = blue.get(at);
            }
        }
        return new CameraFeed.Still(nv21, width, height);
    }

    static byte[] toJpeg(CameraFeed.Still still) {
        YuvImage picture = new YuvImage(still.nv21, ImageFormat.NV21, still.width, still.height, null);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        picture.compressToJpeg(new Rect(0, 0, still.width, still.height), JPEG_QUALITY, jpeg);
        return jpeg.toByteArray();
    }
}
