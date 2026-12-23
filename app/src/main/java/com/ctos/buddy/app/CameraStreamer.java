package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.os.SystemClock;
import android.util.Log;
import com.ctos.buddy.link.CameraZoom;
import com.ctos.buddy.link.DeviceLinkClient;
import com.ctos.buddy.link.Holds;
import com.ctos.buddy.link.LinkConstants;
import com.ctos.buddy.link.VideoSender;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs the camera while someone watches in the console, to which it is streamed, or while the
 * recognition view looks at it. It borrows the wide angle camera from the Vision service and gives it
 * back afterwards. The red recording dot on screen follows setCameraActive and setFacesActive, which
 * cover both uses, so the camera cannot run without it.
 */
final class CameraStreamer {
    private static final String TAG = "CameraStreamer";
    private static final long RETRY_MS = 2_000;
    private static final long STATS_INTERVAL_MS = 10_000;

    private final Context context;
    private final DeviceLinkClient client;
    private final CameraZoom zoom;
    private final AtomicBoolean isKeyPictureWanted = new AtomicBoolean();
    private final Holds holds = new Holds();
    /** Taken by whoever uses the camera: the stream, or face recognition. */
    private final Semaphore use = new Semaphore(1);
    private Thread worker;
    private volatile boolean isWatched;
    private boolean isRecognising;
    /** The last stopped worker, which may still be closing the camera. */
    private Thread previousWorker;

    CameraStreamer(Context context, DeviceLinkClient client, CameraZoom zoom) {
        this.context = context;
        this.client = client;
        this.zoom = zoom;
    }

    /** Starts streaming. When already streaming, another watcher joined and needs a key picture. */
    synchronized void start(int framesPerSecond) {
        isKeyPictureWanted.set(true);
        if (isWatched) {
            return;
        }
        isWatched = true;
        runWhileNeeded(framesPerSecond);
        LinkStatusStore.get().setCameraActive(true);
        LinkStatusStore.get().addEvent(Words.of(R.string.event_camera_on));
    }

    synchronized void stop() {
        if (!isWatched) {
            return;
        }
        isWatched = false;
        runWhileNeeded(LinkConstants.VIDEO_MAX_FPS);
        LinkStatusStore.get().setCameraActive(false);
        LinkStatusStore.get().addEvent(Words.of(R.string.event_camera_off));
    }

    /** Keeps the camera running for the recognition view, with or without somebody watching. */
    synchronized void setRecognising(boolean recognising) {
        isRecognising = recognising;
        runWhileNeeded(LinkConstants.VIDEO_MAX_FPS);
    }

    /** Starts the camera thread when it is first needed and ends it when it no longer is. */
    private void runWhileNeeded(int framesPerSecond) {
        boolean isNeeded = isWatched || isRecognising;
        if (isNeeded && worker == null) {
            Thread closing = previousWorker;
            worker = new Thread(() -> stream(framesPerSecond, closing), "camera-streamer");
            worker.setDaemon(true);
            worker.start();
        } else if (!isNeeded && worker != null) {
            worker.interrupt();
            previousWorker = worker;
            worker = null;
        }
    }

    /** While held the camera is left to the Vision service, a running stream resumes afterwards. */
    void hold(Holds.Reason reason, boolean isHeld) {
        holds.set(reason, isHeld);
    }

    /** Waits for the stream to let go of the camera. Hold it first, and call giveBack when done. */
    boolean borrow(long timeoutMs) throws InterruptedException {
        return use.tryAcquire(timeoutMs, TimeUnit.MILLISECONDS);
    }

    void giveBack() {
        use.release();
    }

    /** True from start to stop: somebody in the console wants to see. */
    boolean isRequested() {
        return isWatched;
    }

    /** For pictures drawn by the recognition view, sent like those of the camera while someone watches. */
    AnnotatedVideo openAnnotatedVideo() throws IOException {
        return new AnnotatedVideo(new FaceOverlay(context), new VideoSender(client),
                () -> isKeyPictureWanted.getAndSet(false));
    }

    private void stream(int framesPerSecond, Thread closing) {
        boolean hasReportedFailure = false;
        String loggedWait = null;
        try {
            if (closing != null) {
                closing.join();
            }
            while (!Thread.currentThread().isInterrupted()) {
                String waitingFor = reasonToWait();
                if (waitingFor != null && !waitingFor.equals(loggedWait)) {
                    Log.i(TAG, "video requested, waiting: " + waitingFor);
                }
                loggedWait = waitingFor;
                String problem = waitingFor != null ? null : streamOnce(framesPerSecond);
                if (problem != null && !hasReportedFailure) {
                    LinkStatusStore.get().addEvent(problem);
                    hasReportedFailure = true;
                }
                Thread.sleep(RETRY_MS);
            }
        } catch (InterruptedException stopRequested) {
            Thread.currentThread().interrupt();
        }
    }

    /** Why the camera cannot be borrowed right now, or null when it can. */
    private String reasonToWait() {
        if (holds.isHeld()) {
            return "held for " + holds;
        }
        return RobotHost.camera() == null ? "the app is paused or the SDK is not ready" : null;
    }

    /** Runs the camera until stopped or broken. Returns what went wrong, or null. */
    private String streamOnce(int framesPerSecond) throws InterruptedException {
        CameraSource source = RobotHost.camera();
        if (source == null) {
            return null; // paused since the check, the next round waits
        }
        use.acquire();
        try {
            return holds.isHeld() ? null : borrowFromVision(source, framesPerSecond);
        } finally {
            use.release();
        }
    }

    private String borrowFromVision(CameraSource source, int framesPerSecond) throws InterruptedException {
        source.releaseCamera();
        try (H264Camera camera = new H264Camera(zoom, framesPerSecond)) {
            camera.open(context);
            LinkReceiver receiver = new LinkReceiver(new VideoSender(client));
            try {
                camera.readUntilDone(receiver);
            } finally {
                receiver.logEnd();
            }
            return null;
        } catch (IOException | CameraAccessException | RuntimeException error) {
            // RuntimeException covers a missing camera permission and codec failures.
            Log.w(TAG, "camera stream failed", error);
            return "Camera failed: " + error.getMessage();
        } finally {
            CameraSource current = RobotHost.camera();
            if (current != null) {
                current.restoreCamera();
            }
        }
    }

    /** Sends the pictures and logs the achieved rate now and then, for checks over adb. */
    private final class LinkReceiver implements H264Camera.Receiver {
        private final VideoSender sender;
        private final long startedAt = SystemClock.elapsedRealtime();
        private long statsSince = startedAt;
        private int totalSent;
        private int totalDropped;
        private int sent;
        private int dropped;
        private long sentBytes;

        LinkReceiver(VideoSender sender) {
            this.sender = sender;
        }

        @Override
        public boolean wantsMore() {
            return !Thread.currentThread().isInterrupted() && !holds.isHeld() && RobotHost.camera() != null;
        }

        @Override
        public boolean takeKeyPictureRequest() {
            return isKeyPictureWanted.getAndSet(false);
        }

        @Override
        public void onPicture(byte[] accessUnit, boolean isKey) {
            if (!isWatched) {
                return; // the camera only runs for the recognition view
            }
            VideoSender.Outcome outcome = sender.send(accessUnit, isKey);
            if (outcome == VideoSender.Outcome.SENT) {
                if (totalSent == 0) {
                    Log.i(TAG, "first picture sent after " + (SystemClock.elapsedRealtime() - startedAt) + " ms");
                }
                sent++;
                totalSent++;
                sentBytes += accessUnit.length;
            } else {
                dropped++;
                totalDropped++;
            }
            if (outcome == VideoSender.Outcome.BACKLOGGED) {
                isKeyPictureWanted.set(true);
            }
            logStats();
        }

        void logEnd() {
            Log.i(TAG, "video ended after " + (SystemClock.elapsedRealtime() - startedAt) + " ms: "
                    + totalSent + " pictures sent, " + totalDropped + " dropped");
        }

        private void logStats() {
            long elapsed = SystemClock.elapsedRealtime() - statsSince;
            if (elapsed < STATS_INTERVAL_MS) {
                return;
            }
            double seconds = elapsed / 1000.0;
            Log.i(TAG, String.format(Locale.ROOT, "video: %.1f pictures a second, %.2f Mbit/s, %d dropped",
                    sent / seconds, sentBytes * 8 / seconds / 1_000_000, dropped));
            statsSince = SystemClock.elapsedRealtime();
            sent = 0;
            dropped = 0;
            sentBytes = 0;
        }
    }
}
