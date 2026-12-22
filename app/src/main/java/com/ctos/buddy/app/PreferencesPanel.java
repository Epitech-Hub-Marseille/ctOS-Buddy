package com.ctos.buddy.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ctos.buddy.R;
import com.ctos.buddy.link.sound.Effect;
import com.ctos.buddy.link.sound.SoundMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The preferences page. It starts locked: a keypad for the maintenance code that an operator or admin sees
 * on their profile in the console. The server checks the code (decision 0022), and the robot opens the
 * settings for as long as the page stays open and untouched for less than two minutes.
 * The unlocked state lives only here, so a restarted app is locked again.
 */
final class PreferencesPanel {
    static final long IDLE_LOCK_MS = 2 * 60_000L;
    private static final int CODE_LENGTH = 8;
    private static final long FORGET_HOLD_MS = 2_000L;

    private final Context context;
    private final FrameLayout container;
    private final Runnable onStandbyChanged;
    private final StringBuilder code = new StringBuilder();
    private final float density;
    private TextView codeView;
    private TextView resultView;
    private boolean isUnlocked;
    private String operator = "";
    private long lastTouchAt;

    PreferencesPanel(Context context, FrameLayout container, Runnable onStandbyChanged) {
        this.context = context;
        this.container = container;
        this.onStandbyChanged = onStandbyChanged;
        this.density = context.getResources().getDisplayMetrics().density;
        showKeypad();
    }

    boolean isUnlocked() {
        return isUnlocked;
    }

    /** Anything touched on the robot keeps it open. */
    void touched() {
        lastTouchAt = System.currentTimeMillis();
    }

    /** Called on every status update and on a timer of the activity: locks after two quiet minutes. */
    void checkIdle(boolean isVisible) {
        if (isUnlocked && isVisible && System.currentTimeMillis() - lastTouchAt >= IDLE_LOCK_MS) {
            lock();
        }
    }

    void lock() {
        isUnlocked = false;
        operator = "";
        code.setLength(0);
        showKeypad();
    }

    /** The server answered the code. */
    void onResult(MaintenanceResult result) {
        if (isUnlocked || resultView == null) {
            return;
        }
        switch (result.kind) {
            case OK:
                isUnlocked = true;
                operator = result.name;
                code.setLength(0);
                touched();
                RobotSounds.get(context).play(Effect.UNLOCK);
                showSettings();
                return;
            case CHECKING:
                resultView.setText(R.string.prefs_checking);
                return;
            case LOCKED:
                resultView.setText(context.getString(R.string.prefs_locked_out, result.waitSeconds));
                break;
            case OFFLINE:
                resultView.setText(R.string.prefs_offline);
                break;
            default:
                resultView.setText(R.string.prefs_wrong);
                break;
        }
        RobotSounds.get(context).play(Effect.REFUSED);
        code.setLength(0);
        renderCode();
    }

    // ---- locked: the keypad ----

    private void showKeypad() {
        container.removeAllViews();
        LinearLayout page = new LinearLayout(context);
        page.setGravity(Gravity.CENTER);
        page.setOrientation(LinearLayout.HORIZONTAL);

        // Left: what this is, the code as it is typed, and the answer.
        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(label(context.getString(R.string.prefs_locked_title), 11, context.getColor(R.color.znos_yellow), true));
        TextView hint = label(context.getString(R.string.prefs_locked_hint), 7, context.getColor(R.color.muted), false);
        hint.setPadding(0, px(4), 0, px(10));
        left.addView(hint);

        codeView = label("", 17, Color.WHITE, true);
        codeView.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        codeView.setLetterSpacing(0.25f);
        codeView.setGravity(Gravity.CENTER);
        codeView.setBackgroundResource(R.drawable.code_field);
        left.addView(codeView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(36)));

        resultView = label("", 8, context.getColor(R.color.znos_yellow), true);
        resultView.setPadding(0, px(6), 0, px(6));
        left.addView(resultView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(34)));

        TextView unlock = new TextView(context, null, 0, R.style.DialogButton);
        unlock.setText(R.string.prefs_unlock);
        unlock.setBackgroundColor(context.getColor(R.color.done));
        unlock.setTextColor(Color.WHITE);
        unlock.setOnClickListener(pressed -> submit());
        LinearLayout.LayoutParams unlockSize = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        unlockSize.setMarginStart(0);
        left.addView(unlock, unlockSize);
        page.addView(left, new LinearLayout.LayoutParams(px(190), ViewGroup.LayoutParams.WRAP_CONTENT));

        // Right: the keys.
        LinearLayout pad = new LinearLayout(context);
        pad.setOrientation(LinearLayout.VERTICAL);
        String keys = "123456789C0<";
        for (int row = 0; row < 4; row++) {
            LinearLayout line = new LinearLayout(context);
            for (int index = 0; index < 3; index++) {
                char key = keys.charAt(row * 3 + index);
                TextView view = new TextView(context, null, 0, R.style.DialKey);
                view.setText(key == '<' ? "⌫" : String.valueOf(key));
                if (key == 'C') {
                    view.setTextColor(context.getColor(R.color.muted));
                }
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(px(52), px(40));
                size.setMargins(px(2), px(2), px(2), px(2));
                view.setLayoutParams(size);
                view.setOnClickListener(pressed -> press(key));
                line.addView(view);
            }
            pad.addView(line);
        }
        LinearLayout.LayoutParams padSize = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        padSize.setMarginStart(px(28));
        page.addView(pad, padSize);

        container.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        renderCode();
    }

    private void press(char key) {
        RobotSounds.get(context).play(Effect.KEY);
        if (key == '<' && code.length() > 0) {
            code.setLength(code.length() - 1);
        } else if (key == 'C') {
            code.setLength(0);
        } else if (Character.isDigit(key) && code.length() < CODE_LENGTH) {
            code.append(key);
        }
        resultView.setText("");
        renderCode();
        if (code.length() == CODE_LENGTH) {
            submit();
        }
    }

    private void renderCode() {
        StringBuilder shown = new StringBuilder();
        for (int index = 0; index < CODE_LENGTH; index++) {
            shown.append(index < code.length() ? '•' : '·');
        }
        codeView.setText(shown);
    }

    private void submit() {
        if (code.length() != CODE_LENGTH) {
            RobotSounds.get(context).play(Effect.DENY);
            return;
        }
        // The code goes to the service and is wiped here. It is never logged or kept.
        context.startService(LinkService.verifyCode(context, code.toString()));
        code.setLength(0);
        renderCode();
    }

    // ---- unlocked: the settings ----

    private void showSettings() {
        container.removeAllViews();
        AppPreferences preferences = AppPreferences.get();
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(px(24), px(10), px(24), px(10));

        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView who = label(context.getString(R.string.prefs_signed_in, operator), 8, context.getColor(R.color.znos_yellow), true);
        top.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView lock = new TextView(context, null, 0, R.style.DialogButton);
        lock.setText(R.string.prefs_lock);
        lock.setMinWidth(px(70));
        lock.setOnClickListener(pressed -> {
            RobotSounds.get(context).play(Effect.LOCK);
            lock();
        });
        top.addView(lock);
        column.addView(top);

        SoundMode current = RobotSounds.get(context).mode();
        column.addView(section(context.getString(R.string.prefs_sound)));
        column.addView(choices(new String[] {
                context.getString(R.string.prefs_sound_all), context.getString(R.string.prefs_sound_effects),
                context.getString(R.string.prefs_sound_off)},
                current.ordinal(), index -> RobotSounds.get(context).setMode(SoundMode.values()[index])));

        column.addView(section(context.getString(R.string.prefs_standby)));
        String[] minutes = new String[AppPreferences.STANDBY_MINUTES.length];
        int selectedMinutes = 0;
        for (int index = 0; index < minutes.length; index++) {
            minutes[index] = context.getString(R.string.prefs_minutes, AppPreferences.STANDBY_MINUTES[index]);
            if (AppPreferences.STANDBY_MINUTES[index] == preferences.standbyMinutes()) {
                selectedMinutes = index;
            }
        }
        column.addView(choices(minutes, selectedMinutes, index -> {
            preferences.setStandbyMinutes(AppPreferences.STANDBY_MINUTES[index]);
            onStandbyChanged.run();
        }));

        column.addView(section(context.getString(R.string.prefs_call_gain)));
        column.addView(choices(new String[] {
                context.getString(R.string.prefs_gain_off), context.getString(R.string.prefs_gain_normal),
                context.getString(R.string.prefs_gain_high)},
                preferences.callGain().ordinal(), index -> preferences.setCallGain(AppPreferences.CallGain.values()[index])));

        // Detaching ends the pairing, so it needs a long press and not a stray touch.
        TextView forget = new TextView(context, null, 0, R.style.DialogButton);
        forget.setText(R.string.prefs_forget);
        forget.setBackgroundColor(context.getColor(R.color.band));
        forget.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams forgetSize = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        forgetSize.topMargin = px(12);
        forgetSize.setMarginStart(0);
        forget.setLayoutParams(forgetSize);
        Runnable detach = () -> {
            RobotSounds.get(context).play(Effect.DENY);
            context.startService(LinkService.forget(context));
            lock();
        };
        forget.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.postDelayed(detach, FORGET_HOLD_MS);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.removeCallbacks(detach);
                    return true;
                default:
                    return true;
            }
        });
        column.addView(forget);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(column);
        container.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private interface Chosen {
        void choose(int index);
    }

    /** A row of tabs of which one is selected, in the look of the rail. */
    private LinearLayout choices(String[] labels, int selected, Chosen chosen) {
        LinearLayout row = new LinearLayout(context);
        List<TextView> tabs = new ArrayList<>();
        for (int index = 0; index < labels.length; index++) {
            int position = index;
            TextView tab = new TextView(context, null, 0, R.style.LevelTab);
            tab.setText(labels[index]);
            tab.setSelected(index == selected);
            tab.setOnClickListener(pressed -> {
                RobotSounds.get(context).play(Effect.CLICK);
                for (int other = 0; other < tabs.size(); other++) {
                    tabs.get(other).setSelected(other == position);
                }
                chosen.choose(position);
            });
            tabs.add(tab);
            row.addView(tab);
        }
        return row;
    }

    private TextView section(String text) {
        TextView view = label(text, 7.5f, context.getColor(R.color.muted), true);
        view.setPadding(0, px(10), 0, px(3));
        return view;
    }

    private TextView label(String text, float size, int color, boolean isBold) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        view.setTypeface(null, isBold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        return view;
    }

    private int px(int dp) {
        return Math.round(dp * density);
    }
}
