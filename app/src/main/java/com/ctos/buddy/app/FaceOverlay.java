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
import java.util.List;

/** Draws a camera picture with a box around every face and the identity beside it. */
final class FaceOverlay {
    private static final float TITLE_SIZE = 0.048f;
    private static final float SUBTITLE_SIZE = 0.036f;
    private static final float LINE_WIDTH = 0.006f;
    private static final float PADDING = 0.016f;
    private static final float DASH_LENGTH = 0.03f;
    private static final float BUTTON_HEIGHT = 0.095f;
    private static final float BUTTON_MIN_WIDTH = 0.22f;
    private static final float BUTTON_TEXT_PER_WIDTH = 0.2f;
    private static final float PROFILER_SCALE_FOR_TWO = 0.75f;
    private static final float PROFILER_SCALE_FOR_MORE = 0.6f;

    private final int knownColor;
    private final int unknownColor;
    private final int labelColor;
    private final int textColor;
    private final Paint picturePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String followingLabel;
    private final String followButtonLabel;
    private final CardPainter card;
    private final ProfilerPainter profiler;
    private boolean isProfilerChosen;

    FaceOverlay(Context context) {
        knownColor = context.getColor(R.color.znos_yellow);
        unknownColor = context.getColor(R.color.text);
        labelColor = context.getColor(R.color.label);
        textColor = context.getColor(R.color.text);
        followingLabel = context.getString(R.string.following_box);
        followButtonLabel = context.getString(R.string.button_follow);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        card = new ProfileCardPainter(context);
        profiler = new ProfilerPainter(context);
    }

    /** Which of the two ways a recognised person is shown on the robot screen. */
    void chooseProfiler(boolean isChosen) {
        isProfilerChosen = isChosen;
    }

    /** For the console: the picture as the camera sees it, without anything to press. */
    void draw(Canvas canvas, RectF area, RecognitionFrame frame) {
        draw(canvas, area, frame, false, null);
    }

    /**
     * For the robot screen, mirrored as people expect it, the text stays readable. While nobody is
     * followed, every recognised face gets a Follow button under its name.
     *
     * @param buttons receives the buttons that were drawn
     */
    void drawOnRobot(Canvas canvas, RectF area, RecognitionFrame frame, List<FollowButton> buttons) {
        draw(canvas, area, frame, true, frame.followedName == null ? buttons : null);
    }

    /** @param buttons null when no Follow buttons are wanted */
    private void draw(Canvas canvas, RectF area, RecognitionFrame frame, boolean isMirrored, List<FollowButton> buttons) {
        // Without a picture the camera is shown by the view behind, already mirrored.
        if (frame.picture != null) {
            canvas.save();
            if (isMirrored) {
                canvas.scale(-1, 1, area.centerX(), area.centerY());
            }
            canvas.drawBitmap(frame.picture, null, area, picturePaint);
            canvas.restore();
        }
        if (frame.followedBox != null) {
            drawFollowed(canvas, area, isMirrored ? frame.followedBox.mirrored() : frame.followedBox);
        }
        // Cards on the robot screen only, the console, which draws unmirrored, has the whole profile
        // beside the video. The profiler shrinks to fit several people, the card is shown for one.
        long knownCount = frame.tags.stream().filter(FaceTag::isKnown).count();
        boolean hasCard = isMirrored && (isProfilerChosen ? knownCount > 0 : knownCount == 1);
        for (FaceTag tag : frame.tags) {
            drawTag(canvas, area, tag, isMirrored ? tag.box.mirrored() : tag.box);
            if (isMirrored && isBlocked(tag)) {
                drawBlockedCard(canvas, area, tag, tag.box.mirrored(), frame.tags.size(), buttons);
            } else if (hasCard && tag.isKnown()) {
                drawCard(canvas, area, tag, tag.box.mirrored(), knownCount, buttons);
            } else {
                drawLabel(canvas, area, tag, isMirrored ? tag.box.mirrored() : tag.box, buttons);
            }
        }
    }

    /** Faces without a profile, and people who did not allow their card to be shown, get no details. */
    private static boolean isBlocked(FaceTag tag) {
        return !tag.isKnown() || tag.person.card == null;
    }

    private void drawBlockedCard(Canvas canvas, RectF area, FaceTag tag, FaceBox box, int faceCount,
            List<FollowButton> buttons) {
        float unit = area.height() * profilerScale(faceCount);
        float width = profiler.width(unit);
        float height = profiler.blockedHeight(unit);
        float[] button = profiler.blockedButtonPlace(unit);
        boolean hasButton = buttons != null && tag.isKnown();
        float buttonHeight = BUTTON_HEIGHT * area.height();
        float[] corner = toPixels(box, area).placeLabel(width, hasButton ? button[1] + buttonHeight : height,
                PADDING * area.height(), area.width(), area.height());
        float x = area.left + corner[0];
        float y = area.top + corner[1];
        profiler.drawBlocked(canvas, new RectF(x, y, x + width, y + height), unit, tag.isKnown());
        if (hasButton) {
            addButton(canvas, area, tag, new float[] {x + button[0], y + button[1], button[2]}, buttons);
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
        FaceBox pixels = toPixels(box, area);
        int color = tag.isKnown() ? knownColor : unknownColor;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(LINE_WIDTH * area.height());
        paint.setColor(color);
        canvas.drawRect(area.left + pixels.left, area.top + pixels.top,
                area.left + pixels.right, area.top + pixels.bottom, paint);
    }

    private static FaceBox toPixels(FaceBox box, RectF area) {
        return new FaceBox(box.left * area.width(), box.top * area.height(),
                box.right * area.width(), box.bottom * area.height());
    }

    private void drawCard(Canvas canvas, RectF area, FaceTag tag, FaceBox box, long knownCount,
            List<FollowButton> buttons) {
        CardPainter painter = isProfilerChosen ? profiler : card;
        float unit = area.height() * (isProfilerChosen ? profilerScale(knownCount) : 1);
        float width = painter.width(unit);
        float height = painter.height(tag.person, unit);
        float[] button = painter.buttonPlace(tag.person, unit);
        // The button keeps its height when the rest shrinks, so it stays easy to press.
        float buttonHeight = BUTTON_HEIGHT * area.height();
        float blockHeight = buttons != null ? Math.max(height, button[1] + buttonHeight) : height;
        float[] corner = toPixels(box, area).placeLabel(width, blockHeight, PADDING * area.height(),
                area.width(), area.height());
        float x = area.left + corner[0];
        float y = area.top + corner[1];
        painter.draw(canvas, tag.person, new RectF(x, y, x + width, y + height), unit);
        if (buttons != null) {
            addButton(canvas, area, tag, new float[] {x + button[0], y + button[1], button[2]}, buttons);
        }
    }

    private static float profilerScale(long knownCount) {
        if (knownCount <= 1) {
            return 1;
        }
        return knownCount == 2 ? PROFILER_SCALE_FOR_TWO : PROFILER_SCALE_FOR_MORE;
    }

    /** @param place left, top and width of the button */
    private void addButton(Canvas canvas, RectF area, FaceTag tag, float[] place, List<FollowButton> buttons) {
        RectF bounds = new RectF(place[0], place[1], place[0] + place[2], place[1] + BUTTON_HEIGHT * area.height());
        float textSize = Math.min(TITLE_SIZE * area.height(), place[2] * BUTTON_TEXT_PER_WIDTH);
        drawButton(canvas, bounds, textSize);
        buttons.add(new FollowButton(tag.person.id, bounds));
    }

    private void drawLabel(Canvas canvas, RectF area, FaceTag tag, FaceBox box, List<FollowButton> buttons) {
        FaceBox face = toPixels(box, area);
        int accent = tag.isKnown() ? knownColor : unknownColor;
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
        boolean hasButton = buttons != null && tag.isKnown();
        float buttonWidth = Math.max(width, BUTTON_MIN_WIDTH * area.height());
        float buttonHeight = BUTTON_HEIGHT * area.height();
        // Placed as one block, so the button stays inside the picture with its name.
        float[] corner = face.placeLabel(hasButton ? buttonWidth : width,
                hasButton ? height + padding / 2 + buttonHeight : height, padding, area.width(), area.height());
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
        if (hasButton) {
            addButton(canvas, area, tag, new float[] {x, y + height + padding / 2, buttonWidth}, buttons);
        }
    }

    private void drawButton(Canvas canvas, RectF bounds, float textSize) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(knownColor);
        canvas.drawRect(bounds, paint);
        paint.setColor(labelColor);
        paint.setTextSize(textSize);
        float textLeft = bounds.centerX() - paint.measureText(followButtonLabel) / 2;
        canvas.drawText(followButtonLabel, textLeft, bounds.centerY() + textSize * 0.35f, paint);
    }
}
