package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import com.bfr.buddysdk.BuddySDK;
import com.ctos.buddy.link.follow.Follow;
import com.ctos.buddy.link.people.FaceTag;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * The pictures of the recognition view, on the robot screen and in the console. The vision service
 * hands out one picture at a time and takes about 80 ms for it, mostly compressing it, which alone
 * limits one caller to about 11 a second. Several threads ask in turn, so those waits overlap. A
 * picture that arrives after a newer one is dropped.
 */
final class PictureStream {
    private static final String TAG = "PictureStream";
    private static final int FETCHERS = 3;
    private static final long REQUEST_SPACING_MS = 1_000 / AnnotatedVideo.FRAMES_PER_SECOND;
    private static final long STATS_INTERVAL_MS = 5_000;
    private static final long FAILURE_PAUSE_MS = 500;

    private final CameraStreamer stream;
    private final String operator;
    private final AtomicReference<List<FaceTag>> tags;
    private final Follow follow;
    private final BooleanSupplier isWanted;
    private final LinkStatusStore status = LinkStatusStore.get();
    private final List<Thread> fetchers = new ArrayList<>();
    private long nextRequestAt;
    // Guarded by this: the pictures are shown one at a time and in order.
    private long shownRequest;
    private AnnotatedVideo video;
    private boolean hasVideoFailed;
    private int shownSinceStats;
    private long statsSince = SystemClock.elapsedRealtime();

    PictureStream(CameraStreamer stream, String operator, AtomicReference<List<FaceTag>> tags, Follow follow,
                  BooleanSupplier isWanted) {
        this.stream = stream;
        this.operator = operator;
        this.tags = tags;
        this.follow = follow;
        this.isWanted = isWanted;
    }

    void start() {
        for (int number = 0; number < FETCHERS; number++) {
            Thread fetcher = new Thread(this::fetch, "recognition-pictures-" + number);
            fetchers.add(fetcher);
            fetcher.start();
        }
    }

    /** Returns once no more pictures are shown. */
    void stop() {
        for (Thread fetcher : fetchers) {
            fetcher.interrupt();
        }
        try {
            for (Thread fetcher : fetchers) {
                fetcher.join();
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        }
        closeVideo();
    }

    private void fetch() {
        try {
            while (isWanted.getAsBoolean() && !Thread.currentThread().isInterrupted()) {
                fetchOne(waitForTurn());
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        }
    }

    private void fetchOne(long request) throws InterruptedException {
        try {
            Bitmap picture = BuddySDK.Vision.getGrandAngleFrame();
            if (picture != null) {
                show(request, picture);
            }
        } catch (RuntimeException error) {
            // The SDK throws while it believes the camera is stopped, which can pass.
            Log.w(TAG, "a picture could not be fetched", error);
            Thread.sleep(FAILURE_PAUSE_MS);
        }
    }

    /** Spreads the requests of the threads evenly. Returns the time of this request, which orders them. */
    private long waitForTurn() throws InterruptedException {
        long turn;
        synchronized (fetchers) {
            turn = Math.max(SystemClock.elapsedRealtime(), nextRequestAt);
            nextRequestAt = turn + REQUEST_SPACING_MS;
        }
        Thread.sleep(Math.max(0, turn - SystemClock.elapsedRealtime()));
        return turn;
    }

    private synchronized void show(long request, Bitmap picture) {
        if (request <= shownRequest || !isWanted.getAsBoolean()) {
            return;
        }
        shownRequest = request;
        RecognitionFrame frame = new RecognitionFrame(picture, tags.get(), operator,
                follow.followedName(), follow.targetBox());
        status.setRecognitionPicture(frame);
        sendToConsole(frame);
        logRate();
    }

    private void sendToConsole(RecognitionFrame frame) {
        if (!stream.isRequested() || hasVideoFailed) {
            closeVideo();
            return;
        }
        try {
            video = video != null ? video : stream.openAnnotatedVideo();
            video.send(frame);
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "the console pictures of the recognition view stopped", error);
            status.addEvent(Words.of(R.string.event_video_failed, error.getMessage()));
            hasVideoFailed = true;
            closeVideo();
        }
    }

    private synchronized void closeVideo() {
        if (video != null) {
            video.close();
            video = null;
        }
    }

    private void logRate() {
        shownSinceStats++;
        long elapsed = SystemClock.elapsedRealtime() - statsSince;
        if (elapsed >= STATS_INTERVAL_MS) {
            Log.i(TAG, String.format(Locale.ROOT, "%.1f pictures a second%s", shownSinceStats * 1_000.0 / elapsed,
                    video != null ? ", " + video.takeCounts() : ""));
            shownSinceStats = 0;
            statsSince = SystemClock.elapsedRealtime();
        }
    }
}
