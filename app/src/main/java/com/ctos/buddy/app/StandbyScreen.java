package com.ctos.buddy.app;

import android.animation.ObjectAnimator;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import com.ctos.buddy.R;
import com.ctos.buddy.link.Standby;

/**
 * The overlay over all other screens while the robot has nothing to do: logo and a pulsing
 * "Standing-By", later plain black. Used from the main thread only.
 */
final class StandbyScreen {
    private static final long CHECK_INTERVAL_MS = 1_000;
    private static final long PULSE_MS = 1_500;
    private static final float PULSE_DIMMEST = 0.25f;
    /** The logo moves this often so the same pixels are not lit for the whole standby. */
    private static final long SHIFT_INTERVAL_MS = 30_000;
    /** Positions around the centre in dp, as x and y. */
    private static final int[][] SHIFTS_DP = {{0, 0}, {40, 24}, {-40, 24}, {-40, -24}, {40, -24}};

    private final Window window;
    private final View overlay;
    private final View content;
    private final ObjectAnimator pulse;
    private final Standby standby = new Standby(SystemClock::elapsedRealtime);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable check = this::checkAgainLater;

    private Standby.Stage shown = Standby.Stage.AWAKE;
    private boolean isInUse;

    StandbyScreen(Window window) {
        this.window = window;
        overlay = window.findViewById(R.id.screen_standby);
        content = window.findViewById(R.id.standby_content);
        pulse = ObjectAnimator.ofFloat(window.findViewById(R.id.text_standby), View.ALPHA, 1f, PULSE_DIMMEST);
        pulse.setDuration(PULSE_MS);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
    }

    /** From the preferences. */
    void setIdleMinutes(int minutes) {
        standby.setIdleBeforeStandbyMs(minutes * 60_000L);
    }

    void start() {
        wake();
        checkAgainLater();
    }

    void stop() {
        handler.removeCallbacks(check);
        pulse.cancel();
    }

    void wake() {
        standby.wake();
        update();
    }

    /** True while the normal screen is hidden. */
    boolean isCovering() {
        return shown != Standby.Stage.AWAKE;
    }

    void setInUse(boolean inUse) {
        isInUse = inUse;
        update();
    }

    private void checkAgainLater() {
        update();
        handler.removeCallbacks(check);
        handler.postDelayed(check, CHECK_INTERVAL_MS);
    }

    private void update() {
        Standby.Stage stage = standby.stage(isInUse);
        if (stage == Standby.Stage.STANDING_BY) {
            moveContent();
        }
        if (stage == shown) {
            return;
        }
        shown = stage;
        overlay.setVisibility(isCovering() ? View.VISIBLE : View.GONE);
        content.setVisibility(stage == Standby.Stage.STANDING_BY ? View.VISIBLE : View.GONE);
        if (stage == Standby.Stage.STANDING_BY) {
            pulse.start();
        } else {
            pulse.cancel();
        }
        setBacklightOff(stage == Standby.Stage.BLACK);
    }

    private void moveContent() {
        int step = (int) (SystemClock.elapsedRealtime() / SHIFT_INTERVAL_MS % SHIFTS_DP.length);
        float density = content.getResources().getDisplayMetrics().density;
        content.setTranslationX(SHIFTS_DP[step][0] * density);
        content.setTranslationY(SHIFTS_DP[step][1] * density);
    }

    /** Black pixels of an LCD are still backlit, so the backlight is turned down as well. */
    private void setBacklightOff(boolean isOff) {
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.screenBrightness = isOff ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
                : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        window.setAttributes(attributes);
    }
}
