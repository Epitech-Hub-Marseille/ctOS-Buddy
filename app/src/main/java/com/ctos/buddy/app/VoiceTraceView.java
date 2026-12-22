package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import com.ctos.buddy.R;
import com.ctos.buddy.link.sound.LevelTrace;

/**
 * Two voices as two traces, the way the AI view of the console draws what it hears: loudness as a
 * zig-zag line, the person at the robot in yellow above and the other side in cyan below, a cyan edge
 * on the left and a yellow one on the right. It keeps the clock of the traces while it is on screen.
 */
public final class VoiceTraceView extends View {
    private static final long TICK_MS = 60;
    /** Loudness of ordinary speech, drawn at the full height of a trace. */
    private static final double FULL_TRACE_LEVEL = 0.15;
    private static final float AMPLITUDE_DP = 12;
    private static final float EDGE_DP = 2;

    private final Paint ours = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint theirs = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint();
    private final Path path = new Path();
    private final float density;
    private final Runnable clock = this::tick;

    public VoiceTraceView(Context context, AttributeSet attributes) {
        super(context, attributes);
        density = getResources().getDisplayMetrics().density;
        ours.setColor(context.getColor(R.color.trace_ours));
        theirs.setColor(context.getColor(R.color.trace_theirs));
        for (Paint line : new Paint[] {ours, theirs}) {
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(density);
            line.setStrokeJoin(Paint.Join.ROUND);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postDelayed(clock, TICK_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(clock);
        super.onDetachedFromWindow();
    }

    /** Silence has to draw as a flat line, so the traces move on even when no sound comes. */
    private void tick() {
        if (isShown()) {
            CallVoice.get().ours.tick();
            CallVoice.get().theirs.tick();
            invalidate();
        }
        postDelayed(clock, TICK_MS);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        edge.setColor(ours.getColor());
        canvas.drawRect(getWidth() - EDGE_DP * density, 0, getWidth(), getHeight(), edge);
        edge.setColor(theirs.getColor());
        canvas.drawRect(0, 0, EDGE_DP * density, getHeight(), edge);
        float left = 2 * EDGE_DP * density;
        float width = getWidth() - 2 * left;
        draw(canvas, CallVoice.get().ours.snapshot(), ours, left, width, getHeight() * 0.25f, 1);
        draw(canvas, CallVoice.get().theirs.snapshot(), theirs, left, width, getHeight() * 0.75f, -1);
    }

    private void draw(Canvas canvas, double[] levels, Paint paint, float left, float width, float middle, int flip) {
        float step = width / (levels.length - 1);
        path.reset();
        for (int index = 0; index < levels.length; index++) {
            double height = Math.min(1, levels[index] / FULL_TRACE_LEVEL) * AMPLITUDE_DP * density
                    * (index % 2 == 0 ? -1 : 1) * flip;
            float y = middle + (float) height;
            if (index == 0) {
                path.moveTo(left, y);
            } else {
                path.lineTo(left + index * step, y);
            }
        }
        canvas.drawPath(path, paint);
    }

    /** For the legend under the view. */
    static int oursColor(Context context) {
        return context.getColor(R.color.trace_ours);
    }

    static int theirsColor(Context context) {
        return context.getColor(R.color.trace_theirs);
    }
}
