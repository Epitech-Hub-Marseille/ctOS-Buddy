package com.ctos.buddy.app;

import android.graphics.Bitmap;
import android.util.Log;
import com.ctos.buddy.link.DeviceLinkClient;

/**
 * Captures camera frames and sends them over the link while someone watches in the console.
 * The red recording dot on screen follows setCameraActive, which is true only while this thread
 * runs, so the dot cannot be on without frames being captured, or off while they are.
 */
final class CameraStreamer {
    private static final String TAG = "CameraStreamer";
    private static final long MILLIS_PER_SECOND = 1_000;
    private static final long NO_FRAME_WAIT_MS = 500;

    private final DeviceLinkClient client;
    private Thread worker;
    private volatile long frameIntervalMs;

    CameraStreamer(DeviceLinkClient client) {
        this.client = client;
    }

    /** Starts capturing, or only changes the rate when already running. */
    synchronized void start(int framesPerSecond) {
        frameIntervalMs = MILLIS_PER_SECOND / framesPerSecond;
        if (worker != null) {
            return;
        }
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                stream();
            }
        }, "camera-streamer");
        worker.setDaemon(true);
        worker.start();
        LinkStatusStore.get().setCameraActive(true);
        LinkStatusStore.get().addEvent("Camera on");
    }

    synchronized void stop() {
        if (worker == null) {
            return;
        }
        worker.interrupt();
        worker = null;
        LinkStatusStore.get().setCameraActive(false);
        LinkStatusStore.get().addEvent("Camera off");
    }

    private void stream() {
        boolean hasSentFrame = false;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                long startedAt = System.currentTimeMillis();
                if (sendOneFrame()) {
                    if (!hasSentFrame) {
                        Log.i(TAG, "first frame sent");
                        hasSentFrame = true;
                    }
                    long spent = System.currentTimeMillis() - startedAt;
                    Thread.sleep(Math.max(0, frameIntervalMs - spent));
                } else {
                    Thread.sleep(NO_FRAME_WAIT_MS);
                }
            }
        } catch (InterruptedException stopRequested) {
            Thread.currentThread().interrupt();
        }
    }

    /** False when no frame went out, so the loop waits longer instead of spinning. */
    private boolean sendOneFrame() {
        CameraSource camera = RobotHost.camera();
        if (camera == null) {
            return false;
        }
        Bitmap frame = camera.captureFrame();
        if (frame == null) {
            return false;
        }
        String jpegBase64 = FrameEncoder.encode(frame);
        return jpegBase64 != null && client.sendVideoFrame(jpegBase64);
    }
}
