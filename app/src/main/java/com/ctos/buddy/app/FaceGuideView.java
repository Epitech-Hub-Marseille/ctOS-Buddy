package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import com.ctos.buddy.R;

/**
 * The camera picture with an outline where the face should be and a box around the face found. It is
 * mirrored, so that a person moves the way they expect, as in front of a mirror.
 */
public class FaceGuideView extends View {
    /** The outline as fractions of the picture: about the size of a face a metre away, with room above. */
    private static final RectF TARGET = new RectF(0.40f, 0.24f, 0.60f, 0.68f);
    private static final float LINE_DP = 2f;

    private final Paint picturePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint targetPaint = linePaint();
    private final Paint facePaint = linePaint();
    private FacePreview preview;

    public FaceGuideView(Context context, AttributeSet attributes) {
        super(context, attributes);
        targetPaint.setColor(context.getColor(R.color.text));
    }

    void show(FacePreview newPreview) {
        preview = newPreview;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (preview == null) {
            return;
        }
        RectF area = new RectF(0, 0, getWidth(), getHeight());
        canvas.save();
        canvas.scale(-1, 1, area.centerX(), area.centerY());
        canvas.drawBitmap(preview.picture, null, area, picturePaint);
        if (preview.face != null) {
            facePaint.setColor(getContext().getColor(preview.isFaceGood ? R.color.charging : R.color.recording));
            canvas.drawRect(scaled(preview.face, area), facePaint);
        }
        canvas.drawOval(scaled(TARGET, area), targetPaint);
        canvas.restore();
    }

    private Paint linePaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(LINE_DP * getResources().getDisplayMetrics().density);
        return paint;
    }

    private static RectF scaled(RectF fractions, RectF area) {
        return new RectF(fractions.left * area.width(), fractions.top * area.height(),
                fractions.right * area.width(), fractions.bottom * area.height());
    }
}
