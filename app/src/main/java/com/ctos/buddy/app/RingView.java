package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import com.ctos.buddy.R;

/** The thick ring of the profile screen, filled clockwise from the top to show a percentage. */
public class RingView extends View {
    private static final float STROKE_DP = 15f;
    private static final float DEGREES_PER_PERCENT = 3.6f;
    private static final float TOP_ANGLE = -90f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private int percent = 0;
    private boolean isCharging;

    public RingView(Context context, AttributeSet attributes) {
        super(context, attributes);
        float stroke = STROKE_DP * getResources().getDisplayMetrics().density;
        for (Paint paint : new Paint[] {track, fill}) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
        }
        track.setColor(context.getColor(R.color.ring_track));
    }

    /** Values below 0 leave only the empty ring. The ring is green while the battery charges. */
    void setLevel(int value, boolean charging) {
        percent = Math.max(0, Math.min(100, value));
        isCharging = charging;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float inset = track.getStrokeWidth() / 2;
        bounds.set(inset, inset, getWidth() - inset, getHeight() - inset);
        canvas.drawOval(bounds, track);
        fill.setColor(getContext().getColor(isCharging ? R.color.charging : R.color.text));
        canvas.drawArc(bounds, TOP_ANGLE, percent * DEGREES_PER_PERCENT, false, fill);
    }
}
