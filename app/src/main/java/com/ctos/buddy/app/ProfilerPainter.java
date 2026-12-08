package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Log;
import com.ctos.buddy.R;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.people.ProfileCard;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The profiler of Watch Dogs: no panel, only strips of text as wide as their words, over the camera
 * picture. White strips say who it is, black ones the facts. Shows the same as ProfileCardPainter.
 *
 * All sizes are shares of the height of the camera picture.
 */
final class ProfilerPainter implements CardPainter {
    private static final String TAG = "ctos.card";
    private static final float PHOTO_SIZE = 0.2f;
    private static final float FRAME = 0.008f;
    private static final float GAP = 0.008f;
    private static final float TEXT_COLUMN = 0.46f;
    private static final float HEADER_ROW = 0.042f;
    private static final float NAME_ROW = 0.054f;
    private static final float FACT_ROW = 0.042f;
    private static final float TEXT_SHARE_OF_ROW = 0.7f;
    private static final float CODE_MARK_WIDTH = 0.012f;
    private static final float SMALL_TEXT_SHARE_OF_ROW = 0.55f;
    private static final int MOSAIC_CELLS = 8;
    private static final int MOSAIC_MAX_GRAY = 200;
    private static final long MOSAIC_STEP_MS = 150;
    private static final float LOCK_SHARE = 0.5f;

    private final int white;
    private final int black;
    private final int missingColor;
    private final String appName;
    private final String roleLabel;
    private final String restrictedName;
    private final String restrictedTitle;
    private final String unregisteredName;
    private final String unregisteredTitle;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final PhotoCache photos = new PhotoCache();

    /** One strip of text. markColor is a clearance color, null for the others. */
    private static final class Strip {
        final String text;
        final float height;
        final boolean isWhite;
        final Integer markColor;
        final boolean isAlert;
        final float textShare;

        Strip(String text, float height, boolean isWhite, Integer markColor) {
            this(text, height, isWhite, markColor, false, TEXT_SHARE_OF_ROW);
        }

        /** isAlert strips are white on red, for what may not be shown. */
        Strip(String text, float height, boolean isWhite, Integer markColor, boolean isAlert, float textShare) {
            this.text = text;
            this.height = height;
            this.isWhite = isWhite;
            this.markColor = markColor;
            this.isAlert = isAlert;
            this.textShare = textShare;
        }
    }

    ProfilerPainter(Context context) {
        white = context.getColor(R.color.text);
        black = context.getColor(R.color.surface);
        missingColor = context.getColor(R.color.recording);
        appName = context.getString(R.string.profiler_name);
        roleLabel = context.getString(R.string.card_role);
        restrictedName = context.getString(R.string.restricted_name);
        restrictedTitle = context.getString(R.string.restricted_title);
        unregisteredName = context.getString(R.string.unregistered_name);
        unregisteredTitle = context.getString(R.string.unregistered_title);
    }

    @Override
    public float width(float pictureHeight) {
        return (PHOTO_SIZE + GAP + TEXT_COLUMN) * pictureHeight;
    }

    @Override
    public float height(Person person, float pictureHeight) {
        float textHeight = 0;
        for (Strip strip : stripsOf(person)) {
            textHeight += strip.height;
        }
        return (HEADER_ROW + GAP + Math.max(PHOTO_SIZE, textHeight)) * pictureHeight;
    }

    /** Right under the photo, as wide as it. */
    @Override
    public float[] buttonPlace(Person person, float pictureHeight) {
        float top = (HEADER_ROW + GAP + PHOTO_SIZE + GAP) * pictureHeight;
        return new float[] {0, top, PHOTO_SIZE * pictureHeight};
    }

    @Override
    public void draw(Canvas canvas, Person person, RectF bounds, float unit) {
        paint.setStyle(Paint.Style.FILL);
        drawStrip(canvas, new Strip(appName, HEADER_ROW, false, null), bounds.left, bounds.top, unit);
        float top = bounds.top + (HEADER_ROW + GAP) * unit;
        drawPhoto(canvas, person, new RectF(bounds.left, top, bounds.left + PHOTO_SIZE * unit, top + PHOTO_SIZE * unit), unit);
        float textLeft = bounds.left + (PHOTO_SIZE + GAP) * unit;
        for (Strip strip : stripsOf(person)) {
            drawStrip(canvas, strip, textLeft, top, unit);
            top += strip.height * unit;
        }
    }

    /** The card of a face without a profile, or of a person who did not allow their card to be shown. */
    float blockedHeight(float pictureHeight) {
        return (HEADER_ROW + GAP + PHOTO_SIZE) * pictureHeight;
    }

    /** Right under the photo, as wide as it, like the button of a full card. */
    float[] blockedButtonPlace(float pictureHeight) {
        return new float[] {0, (HEADER_ROW + GAP + PHOTO_SIZE + GAP) * pictureHeight, PHOTO_SIZE * pictureHeight};
    }

    /**
     * Mosaic in place of the photo and two strips. Restricted: red lock and red strips, "Restricted,
     * Restricted" over RESTRICTED. Not registered: no lock, and the name is smaller to stay on its line.
     */
    void drawBlocked(Canvas canvas, RectF bounds, float unit, boolean isRestricted) {
        paint.setStyle(Paint.Style.FILL);
        drawStrip(canvas, new Strip(appName, HEADER_ROW, false, null), bounds.left, bounds.top, unit);
        float top = bounds.top + (HEADER_ROW + GAP) * unit;
        RectF photo = new RectF(bounds.left, top, bounds.left + PHOTO_SIZE * unit, top + PHOTO_SIZE * unit);
        drawMosaic(canvas, photo);
        if (isRestricted) {
            drawLock(canvas, photo);
        }
        float textLeft = bounds.left + (PHOTO_SIZE + GAP) * unit;
        Strip name = isRestricted
                ? new Strip(restrictedName, NAME_ROW, true, null, true, TEXT_SHARE_OF_ROW)
                : new Strip(unregisteredName, FACT_ROW, true, null, false, SMALL_TEXT_SHARE_OF_ROW);
        Strip title = isRestricted
                ? new Strip(restrictedTitle, NAME_ROW, true, null, true, TEXT_SHARE_OF_ROW)
                : new Strip(unregisteredTitle, FACT_ROW, true, null, false, TEXT_SHARE_OF_ROW);
        drawStrip(canvas, name, textLeft, top, unit);
        drawStrip(canvas, title, textLeft, top + name.height * unit, unit);
    }

    /** Coarse static, made again every MOSAIC_STEP_MS, as dark as to keep the red lock readable. */
    private void drawMosaic(Canvas canvas, RectF frame) {
        paint.setColor(black);
        canvas.drawRect(frame, paint);
        Random random = new Random(System.currentTimeMillis() / MOSAIC_STEP_MS);
        float cell = frame.width() / MOSAIC_CELLS;
        for (int row = 0; row < MOSAIC_CELLS; row++) {
            for (int column = 0; column < MOSAIC_CELLS; column++) {
                int gray = random.nextInt(MOSAIC_MAX_GRAY);
                paint.setColor(Color.rgb(gray, gray, gray));
                canvas.drawRect(frame.left + column * cell, frame.top + row * cell,
                        frame.left + (column + 1) * cell, frame.top + (row + 1) * cell, paint);
            }
        }
    }

    /** A padlock in red with a thin dark outline under it, so it shows over any static. */
    private void drawLock(Canvas canvas, RectF frame) {
        float size = frame.width() * LOCK_SHARE;
        float left = frame.centerX() - size / 2;
        float top = frame.centerY() - size / 2;
        RectF body = new RectF(left, top + size * 0.42f, left + size, top + size);
        RectF shackle = new RectF(left + size * 0.2f, top, left + size * 0.8f, top + size * 0.8f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 2; pass++) {
            boolean isOutline = pass == 0;
            paint.setColor(isOutline ? Color.argb(190, 0, 0, 0) : missingColor);
            paint.setStrokeWidth(size * (isOutline ? 0.2f : 0.1f));
            canvas.drawArc(shackle, 180, 180, false, paint);
            canvas.drawLine(shackle.left, shackle.centerY(), shackle.left, body.top, paint);
            canvas.drawLine(shackle.right, shackle.centerY(), shackle.right, body.top, paint);
            canvas.drawRoundRect(body, size * 0.1f, size * 0.1f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
        canvas.drawCircle(body.centerX(), body.centerY(), size * 0.07f, paint);
    }

    private List<Strip> stripsOf(Person person) {
        List<Strip> strips = new ArrayList<>();
        strips.add(new Strip(surnameFirst(person.name), NAME_ROW, true, null));
        ProfileCard card = person.card;
        if (card != null && card.title != null) {
            strips.add(new Strip(card.title, NAME_ROW, true, null));
        }
        strips.add(new Strip(roleLabel + ": " + person.role, FACT_ROW, false, null));
        if (card == null) {
            return strips;
        }
        for (String department : card.departments) {
            strips.add(new Strip(department, FACT_ROW, false, null));
        }
        for (ProfileCard.Clearance clearance : card.clearances) {
            String site = clearance.site == null ? "" : " · " + clearance.site;
            String text = clearance.code + " " + clearance.name + site;
            strips.add(new Strip(text, FACT_ROW, false, parseColor(clearance.color)));
        }
        return strips;
    }

    private void drawPhoto(Canvas canvas, Person person, RectF frame, float unit) {
        paint.setColor(black);
        canvas.drawRect(frame, paint);
        Bitmap photo = photos.decode(person.card == null ? null : person.card.photo);
        if (photo != null) {
            RectF inside = new RectF(frame);
            inside.inset(FRAME * unit, FRAME * unit);
            canvas.drawBitmap(photo, null, inside, paint);
        } else {
            MissingPhoto.draw(canvas, frame, missingColor);
        }
    }

    private void drawStrip(Canvas canvas, Strip strip, float left, float top, float unit) {
        float height = strip.height * unit;
        float inset = height * 0.2f;
        float mark = strip.markColor == null ? 0 : CODE_MARK_WIDTH * unit;
        paint.setTextSize(height * strip.textShare);
        String text = shorten(strip.text, TEXT_COLUMN * unit - mark - 2 * inset);
        paint.setColor(strip.isAlert ? missingColor : strip.isWhite ? white : black);
        canvas.drawRect(left, top, left + mark + paint.measureText(text) + 2 * inset, top + height, paint);
        if (strip.markColor != null) {
            paint.setColor(strip.markColor);
            canvas.drawRect(left, top, left + mark, top + height, paint);
        }
        if (strip.markColor == null) {
            paint.setColor(strip.isWhite && !strip.isAlert ? black : white);
        }
        canvas.drawText(text, left + mark + inset, top + height * 0.75f, paint);
    }

    private String shorten(String text, float width) {
        int fitting = paint.breakText(text, true, width, null);
        return fitting >= text.length() ? text : text.substring(0, Math.max(0, fitting - 1)) + "…";
    }

    private int parseColor(String color) {
        try {
            return Color.parseColor(color);
        } catch (IllegalArgumentException unreadable) {
            Log.w(TAG, "unknown clearance color " + color + ", drawn white");
            return white;
        }
    }

    /** "Ada Martin" becomes "Martin, Ada". The first word is taken as the given name. */
    private static String surnameFirst(String name) {
        int space = name.indexOf(' ');
        return space < 0 ? name : name.substring(space + 1) + ", " + name.substring(0, space);
    }
}
