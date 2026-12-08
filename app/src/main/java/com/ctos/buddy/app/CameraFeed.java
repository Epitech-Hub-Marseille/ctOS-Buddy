package com.ctos.buddy.app;

import android.view.Surface;

/**
 * What the recognition view shares with the running camera: the surface of the screen to show the
 * picture on, and single pictures asked for now and then. The camera stays at its full rate.
 */
final class CameraFeed {
    /** A picture in the NV21 layout, which Android can compress to JPEG. */
    static final class Still {
        final byte[] nv21;
        final int width;
        final int height;

        Still(byte[] nv21, int width, int height) {
            this.nv21 = nv21;
            this.width = width;
            this.height = height;
        }
    }

    private static final CameraFeed INSTANCE = new CameraFeed();

    private volatile Surface preview;
    private boolean isStillWanted;
    private Still still;

    static CameraFeed get() {
        return INSTANCE;
    }

    /** @param surface null when the screen no longer shows the camera */
    void setPreview(Surface surface) {
        preview = surface;
    }

    Surface preview() {
        return preview;
    }

    /** @return the next picture of the camera, or null when none came in time */
    synchronized Still take(long timeoutMs) throws InterruptedException {
        still = null;
        isStillWanted = true;
        long deadline = System.nanoTime() + timeoutMs * 1_000_000;
        while (still == null) {
            long left = (deadline - System.nanoTime()) / 1_000_000;
            if (left <= 0) {
                break;
            }
            wait(left);
        }
        isStillWanted = false;
        return still;
    }

    /** For the camera: true once for every picture asked for. */
    synchronized boolean claimStillRequest() {
        boolean wasWanted = isStillWanted;
        isStillWanted = false;
        return wasWanted;
    }

    synchronized void deliver(Still picture) {
        still = picture;
        notifyAll();
    }
}
