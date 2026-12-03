package com.ctos.buddy.app;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.Surface;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.VideoSender;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * The video of the console while the recognition view runs. The vision service has the camera then,
 * so its pictures are drawn with the names onto the encoder instead of the camera writing into it.
 */
final class AnnotatedVideo implements AutoCloseable {
    /** About what the pictures of the vision service allow. */
    static final int FRAMES_PER_SECOND = 20;
    private static final long OUTPUT_WAIT_US = 10_000;
    /** The encoder counts key pictures in frames, which come too slowly here, so they are asked for. */
    private static final long KEY_PICTURE_MS = LinkConstants.VIDEO_KEY_PICTURE_SECONDS * 1_000L;

    private final H264Encoder encoder;
    private final FaceOverlay overlay;
    private final VideoSender sender;
    private final BooleanSupplier isKeyPictureAsked;
    private boolean isKeyPictureNeeded;
    private long keyAskedAt;
    private int sent;
    private int dropped;

    AnnotatedVideo(FaceOverlay overlay, VideoSender sender, BooleanSupplier isKeyPictureAsked) throws IOException {
        this.overlay = overlay;
        this.sender = sender;
        this.isKeyPictureAsked = isKeyPictureAsked;
        encoder = new H264Encoder(FRAMES_PER_SECOND);
    }

    void send(RecognitionFrame frame) {
        long now = SystemClock.elapsedRealtime();
        if (isKeyPictureAsked.getAsBoolean() || isKeyPictureNeeded || now - keyAskedAt >= KEY_PICTURE_MS) {
            encoder.requestKeyPicture();
            isKeyPictureNeeded = false;
            keyAskedAt = now;
        }
        draw(frame);
        // Waits briefly for this picture, then takes whatever else is ready without waiting.
        boolean hasMore = encoder.drain(OUTPUT_WAIT_US, this::forward);
        while (hasMore) {
            hasMore = encoder.drain(0, this::forward);
        }
    }

    /** What reached the link since the last call, to see over adb whether the console gets a live view. */
    String takeCounts() {
        String counts = sent + " sent to the console, " + dropped + " dropped";
        sent = 0;
        dropped = 0;
        return counts;
    }

    private void draw(RecognitionFrame frame) {
        Surface surface = encoder.input();
        Canvas canvas = surface.lockHardwareCanvas();
        try {
            RectF whole = new RectF(0, 0, LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT);
            overlay.draw(canvas, whole, frame, false);
        } finally {
            surface.unlockCanvasAndPost(canvas);
        }
    }

    private void forward(byte[] accessUnit, boolean isKey) {
        VideoSender.Outcome outcome = sender.send(accessUnit, isKey);
        if (outcome == VideoSender.Outcome.SENT) {
            sent++;
        } else {
            dropped++;
        }
        if (outcome == VideoSender.Outcome.BACKLOGGED) {
            isKeyPictureNeeded = true;
        }
    }

    @Override
    public void close() {
        encoder.close();
    }
}
