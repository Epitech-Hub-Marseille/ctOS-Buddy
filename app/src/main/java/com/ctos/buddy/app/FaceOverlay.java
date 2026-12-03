package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import com.ctos.buddy.R;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;

/** Draws a camera picture with a box around every face and the identity beside it. */
final class FaceOverlay {
    private static final float TITLE_SIZE = 0.048f;
    private static final float SUBTITLE_SIZE = 0.036f;
    private static final float LINE_WIDTH = 0.006f;
    private static final float PADDING = 0.016f;
    private static final float DASH_LENGTH = 0.03f;

    private final int knownColor;
    private final int unknownColor;
    private final int labelColor;
    private final int textColor;
    private final Paint picturePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String followingLabel;

    FaceOverlay(Context context) {
        knownColor = context.getColor(R.color.znos_yellow);
        unknownColor = context.getColor(R.color.text);
        labelColor = context.getColor(R.color.label);
        textColor = context.getColor(R.color.text);
        followingLabel = context.getString(R.string.following_box);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** @param isMirrored for the robot screen, where people expect a mirror. The text stays readable. */
    void draw(Canvas canvas, RectF area, RecognitionFrame frame, boolean isMirrored) {
        canvas.save();
        if (isMirrored) {
            canvas.scale(-1, 1, area.centerX(), area.centerY());
        }
        canvas.drawBitmap(frame.picture, null, area, picturePaint);
        canvas.restore();
        if (frame.followedBox != null) {
            drawFollowed(canvas, area, isMirrored ? frame.followedBox.mirrored() : frame.followedBox);
        }
        for (FaceTag tag : frame.tags) {
            drawTag(canvas, area, tag, isMirrored ? tag.box.mirrored() : tag.box);
        }
    }

    /** A dashed box around what the robot steers towards, which is a body when the face cannot be seen. */
    private void drawFollowed(Canvas canvas, RectF area, FaceBox box) {
        float dash = DASH_LENGTH * area.height();
        float left = area.left + box.left * area.width();
        float top = area.top + box.top * area.height();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(LINE_WIDTH * area.height());
        paint.setColor(knownColor);
        paint.setPathEffect(new DashPathEffect(new float[] {dash, dash / 2}, 0));
        canvas.drawRect(left, top, area.left + box.right * area.width(), area.top + box.bottom * area.height(), paint);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(SUBTITLE_SIZE * area.height());
        // Above the box, the bottom of a body is where the caption and the logo of the screen are.
        float baseline = Math.max(top - PADDING * area.height(), area.top + (SUBTITLE_SIZE + PADDING) * area.height());
        canvas.drawText(followingLabel, left, baseline, paint);
    }

    private void drawTag(Canvas canvas, RectF area, FaceTag tag, FaceBox box) {
        FaceBox pixels = new FaceBox(box.left * area.width(), box.top * area.height(),
                box.right * area.width(), box.bottom * area.height());
        int color = tag.isKnown() ? knownColor : unknownColor;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(LINE_WIDTH * area.height());
        paint.setColor(color);
        canvas.drawRect(area.left + pixels.left, area.top + pixels.top,
                area.left + pixels.right, area.top + pixels.bottom, paint);
        drawLabel(canvas, area, tag, pixels, color);
    }

    private void drawLabel(Canvas canvas, RectF area, FaceTag tag, FaceBox face, int accent) {
        float padding = PADDING * area.height();
        float titleSize = TITLE_SIZE * area.height();
        float subtitleSize = tag.subtitle().isEmpty() ? 0 : SUBTITLE_SIZE * area.height();
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(titleSize);
        float textWidth = paint.measureText(tag.title());
        paint.setTextSize(subtitleSize);
        textWidth = Math.max(textWidth, paint.measureText(tag.subtitle()));
        float width = textWidth + 3 * padding;
        float height = titleSize + subtitleSize + 3 * padding;
        float[] corner = face.placeLabel(width, height, padding, area.width(), area.height());
        float x = area.left + corner[0];
        float y = area.top + corner[1];
        paint.setColor(labelColor);
        canvas.drawRect(x, y, x + width, y + height, paint);
        paint.setColor(accent);
        canvas.drawRect(x, y, x + padding / 2, y + height, paint);
        paint.setColor(textColor);
        paint.setTextSize(titleSize);
        canvas.drawText(tag.title(), x + 1.5f * padding, y + padding + titleSize * 0.85f, paint);
        paint.setColor(accent);
        paint.setTextSize(subtitleSize);
        canvas.drawText(tag.subtitle(), x + 1.5f * padding, y + 2 * padding + titleSize + subtitleSize * 0.85f, paint);
    }
}
