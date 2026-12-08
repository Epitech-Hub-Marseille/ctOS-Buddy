package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.Log;
import com.ctos.buddy.R;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.people.ProfileCard;
import java.util.Collections;
import java.util.List;

/**
 * Draws the profile of a recognised person the way the web console lists it (RecognisedPeople and
 * ProfileFacts in ctOS). Drawn on the canvas rather than with views, because it moves with the face.
 *
 * All sizes are shares of the height of the camera picture.
 */
final class ProfileCardPainter implements CardPainter {
    private static final String TAG = "ctos.card";
    private static final float WIDTH = 0.62f;
    private static final float PADDING = 0.02f;
    private static final float GAP_TO_BUTTON = 0.008f;
    private static final float ACCENT_WIDTH = 0.01f;
    private static final float PHOTO_SIZE = 0.13f;
    private static final float NAME_SIZE = 0.042f;
    private static final float TEXT_SIZE = 0.03f;
    private static final float TAG_TEXT_SIZE = 0.025f;
    private static final float ROW = 0.044f;
    private static final float TAG_ROW = 0.048f;
    private static final float BADGE_BORDER = 0.003f;
    private final int cardColor;
    private final int borderColor;
    private final int mutedColor;
    private final int textColor;
    private final int inViewColor;
    private final int departmentColor;
    private final int missingColor;
    private final String inViewLabel;
    private final String roleLabel;
    private final String departmentsLabel;
    private final String clearanceLabel;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private final PhotoCache photos = new PhotoCache();

    ProfileCardPainter(Context context) {
        cardColor = context.getColor(R.color.card);
        borderColor = context.getColor(R.color.card_border);
        mutedColor = context.getColor(R.color.card_muted);
        textColor = context.getColor(R.color.text);
        inViewColor = context.getColor(R.color.card_in_view);
        departmentColor = context.getColor(R.color.card_department);
        missingColor = context.getColor(R.color.recording);
        inViewLabel = context.getString(R.string.card_in_view);
        roleLabel = context.getString(R.string.card_role);
        departmentsLabel = context.getString(R.string.card_departments);
        clearanceLabel = context.getString(R.string.card_clearance);
    }

    @Override
    public float width(float pictureHeight) {
        return WIDTH * pictureHeight;
    }

    @Override
    public float height(Person person, float pictureHeight) {
        float height = PADDING + PHOTO_SIZE + PADDING + ROW + PADDING;
        height += listHeight(departmentsOf(person).size()) + listHeight(clearancesOf(person).size());
        return height * pictureHeight;
    }

    /** Under the card, in line with the photo and as wide as it. */
    @Override
    public float[] buttonPlace(Person person, float pictureHeight) {
        float left = (ACCENT_WIDTH + PADDING) * pictureHeight;
        float top = height(person, pictureHeight) + GAP_TO_BUTTON * pictureHeight;
        return new float[] {left, top, PHOTO_SIZE * pictureHeight};
    }

    @Override
    public void draw(Canvas canvas, Person person, RectF bounds, float unit) {
        paint.setStyle(Paint.Style.FILL);
        fill(canvas, bounds, cardColor);
        fill(canvas, new RectF(bounds.left, bounds.top, bounds.left + ACCENT_WIDTH * unit, bounds.bottom), inViewColor);
        float left = bounds.left + (ACCENT_WIDTH + PADDING) * unit;
        float right = bounds.right - PADDING * unit;
        float top = bounds.top + PADDING * unit;
        drawHeading(canvas, person, new RectF(left, top, right, top + PHOTO_SIZE * unit), unit);
        top += (PHOTO_SIZE + PADDING) * unit;
        drawText(canvas, roleLabel, left, top + TEXT_SIZE * unit, TEXT_SIZE * unit, mutedColor);
        String role = capitalise(person.role);
        paint.setTextSize(TEXT_SIZE * unit);
        drawText(canvas, role, right - paint.measureText(role), top + TEXT_SIZE * unit, TEXT_SIZE * unit, textColor);
        top += ROW * unit;
        top = drawDepartments(canvas, departmentsOf(person), new RectF(left, top, right, bounds.bottom), unit);
        drawClearances(canvas, clearancesOf(person), new RectF(left, top, right, bounds.bottom), unit);
    }

    /** Photo on the left, then name, job title and "in view". */
    private void drawHeading(Canvas canvas, Person person, RectF bounds, float unit) {
        RectF photoBounds = new RectF(bounds.left, bounds.top, bounds.left + bounds.height(), bounds.bottom);
        Bitmap photo = photos.decode(person.card == null ? null : person.card.photo);
        if (photo != null) {
            canvas.drawBitmap(photo, null, photoBounds, paint);
        } else {
            fill(canvas, photoBounds, borderColor);
            MissingPhoto.draw(canvas, photoBounds, missingColor);
        }
        float left = photoBounds.right + PADDING * unit;
        float width = bounds.right - left;
        float nameBaseline = bounds.top + NAME_SIZE * unit;
        drawText(canvas, shorten(person.name, NAME_SIZE * unit, width), left, nameBaseline, NAME_SIZE * unit, textColor);
        if (person.card != null && person.card.title != null) {
            drawText(canvas, shorten(person.card.title, TEXT_SIZE * unit, width), left,
                    nameBaseline + ROW * unit, TEXT_SIZE * unit, mutedColor);
        }
        drawText(canvas, inViewLabel, left, bounds.bottom, TAG_TEXT_SIZE * unit, inViewColor);
    }

    /** One filled tag per line under the label. Returns where the next block starts. */
    private float drawDepartments(Canvas canvas, List<String> departments, RectF bounds, float unit) {
        if (departments.isEmpty()) {
            return bounds.top;
        }
        drawText(canvas, departmentsLabel, bounds.left, bounds.top + TEXT_SIZE * unit, TEXT_SIZE * unit, mutedColor);
        float top = bounds.top + ROW * unit;
        float textSize = TAG_TEXT_SIZE * unit;
        float inset = textSize * 0.4f;
        for (String department : departments) {
            String text = shorten("#" + department.toUpperCase(), textSize, bounds.width() - 2 * inset);
            paint.setTextSize(textSize);
            RectF tag = new RectF(bounds.left, top, bounds.left + paint.measureText(text) + 2 * inset, top + textSize * 1.6f);
            fill(canvas, tag, departmentColor);
            drawText(canvas, text, tag.left + inset, tag.top + textSize * 1.15f, textSize, textColor);
            top += TAG_ROW * unit;
        }
        return top;
    }

    /** Like ClearanceBadge in the console: a border and the code in the color of the level. */
    private void drawClearances(Canvas canvas, List<ProfileCard.Clearance> clearances, RectF bounds, float unit) {
        if (clearances.isEmpty()) {
            return;
        }
        drawText(canvas, clearanceLabel, bounds.left, bounds.top + TEXT_SIZE * unit, TEXT_SIZE * unit, mutedColor);
        float top = bounds.top + ROW * unit;
        float textSize = TAG_TEXT_SIZE * unit;
        float inset = textSize * 0.4f;
        for (ProfileCard.Clearance clearance : clearances) {
            int color = parseColor(clearance.color);
            String name = clearance.site == null ? clearance.name : clearance.name + " · " + clearance.site;
            paint.setTextSize(textSize);
            float codeWidth = paint.measureText(clearance.code);
            String shownName = shorten(name, textSize, bounds.width() - codeWidth - 3 * inset);
            float width = codeWidth + paint.measureText(shownName) + 3 * inset;
            RectF badge = new RectF(bounds.left, top, bounds.left + width, top + textSize * 1.6f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(BADGE_BORDER * unit);
            paint.setColor(color);
            canvas.drawRect(badge, paint);
            paint.setStyle(Paint.Style.FILL);
            float baseline = badge.top + textSize * 1.15f;
            drawText(canvas, clearance.code, badge.left + inset, baseline, textSize, color);
            drawText(canvas, shownName, badge.left + 2 * inset + codeWidth, baseline, textSize, mutedColor);
            top += TAG_ROW * unit;
        }
    }

    private int parseColor(String color) {
        try {
            return Color.parseColor(color);
        } catch (IllegalArgumentException unreadable) {
            Log.w(TAG, "unknown clearance color " + color + ", drawn grey");
            return mutedColor;
        }
    }

    private static float listHeight(int entries) {
        return entries == 0 ? 0 : ROW + entries * TAG_ROW;
    }

    private static List<String> departmentsOf(Person person) {
        return person.card == null ? Collections.emptyList() : person.card.departments;
    }

    private static List<ProfileCard.Clearance> clearancesOf(Person person) {
        return person.card == null ? Collections.emptyList() : person.card.clearances;
    }

    private void fill(Canvas canvas, RectF bounds, int color) {
        paint.setColor(color);
        canvas.drawRect(bounds, paint);
    }

    private void drawText(Canvas canvas, String text, float x, float baseline, float size, int color) {
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(size);
        paint.setColor(color);
        canvas.drawText(text, x, baseline, paint);
    }

    private String shorten(String text, float size, float width) {
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(size);
        int fitting = paint.breakText(text, true, width, null);
        return fitting >= text.length() ? text : text.substring(0, Math.max(0, fitting - 1)) + "…";
    }

    private static String capitalise(String word) {
        return word.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }
}
