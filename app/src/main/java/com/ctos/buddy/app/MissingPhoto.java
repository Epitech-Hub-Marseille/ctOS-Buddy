package com.ctos.buddy.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** The red X in place of a face that may not be shown, or that the profile does not have. */
final class MissingPhoto {
    private static final float MARGIN_SHARE = 0.2f;
    private static final float LINE_SHARE = 0.08f;

    private MissingPhoto() {
    }

    static void draw(Canvas canvas, RectF frame, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStrokeWidth(frame.width() * LINE_SHARE);
        RectF cross = new RectF(frame);
        cross.inset(frame.width() * MARGIN_SHARE, frame.height() * MARGIN_SHARE);
        canvas.drawLine(cross.left, cross.top, cross.right, cross.bottom, paint);
        canvas.drawLine(cross.right, cross.top, cross.left, cross.bottom, paint);
    }
}
