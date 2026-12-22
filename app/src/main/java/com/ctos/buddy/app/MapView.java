package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;
import com.ctos.buddy.R;
import com.ctos.buddy.link.nav.MapPlan;
import com.ctos.buddy.link.nav.Pose;

/**
 * One level of the building drawn from the outlines the server sent, with the robot on it: an arrow
 * for where it faces and a halo as wide as the doubt about its position. Nothing here can be
 * tapped, the robot is never sent anywhere from this screen.
 */
public final class MapView extends View {
    private static final float MARGIN_DP = 6;
    private static final float ARROW_DP = 7;
    private static final float NAME_SP = 6;
    /** Halo around the robot: this many metres when sure, this many more when lost. */
    private static final double HALO_SURE_M = 0.6;
    private static final double HALO_DOUBT_M = 4;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint robot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Rect text = new Rect();
    private final float density;

    private MapPlan plan;
    private String levelId;
    private Pose pose;

    public MapView(Context context, android.util.AttributeSet attributes) {
        super(context, attributes);
        density = getResources().getDisplayMetrics().density;
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(density);
        outline.setColor(context.getColor(R.color.muted));
        name.setColor(context.getColor(R.color.text));
        name.setTextAlign(Paint.Align.CENTER);
        name.setTextSize(NAME_SP * getResources().getDisplayMetrics().scaledDensity);
    }

    void show(MapPlan newPlan, String newLevelId, Pose newPose) {
        plan = newPlan;
        levelId = newLevelId;
        pose = newPose;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        MapPlan.Level level = plan == null || levelId == null ? null : plan.level(levelId);
        if (level == null) {
            return;
        }
        float margin = MARGIN_DP * density;
        float scale = (float) Math.min((getWidth() - 2 * margin) / level.width, (getHeight() - 2 * margin) / level.height);
        float left = (getWidth() - (float) level.width * scale) / 2;
        float bottom = (getHeight() + (float) level.height * scale) / 2;

        MapPlan.Place here = pose != null && pose.isKnown() && levelId.equals(pose.level) ? plan.placeAt(levelId, pose.x, pose.y) : null;
        for (MapPlan.Place place : plan.placesOn(levelId)) {
            outlinePlace(place, left, bottom, scale);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(getContext().getColor(place == here ? R.color.znos_yellow : colorOf(place.kind)));
            if (place == here) {
                fill.setAlpha(0x66);
            }
            canvas.drawPath(path, fill);
            canvas.drawPath(path, outline);
        }
        for (MapPlan.Place place : plan.placesOn(levelId)) {
            drawName(canvas, place, left, bottom, scale);
        }
        if (levelId.equals(plan.dockLevel)) {
            fill.setColor(getContext().getColor(R.color.znos_yellow));
            fill.setAlpha(0xFF);
            float x = left + (float) plan.dockX * scale;
            float y = bottom - (float) plan.dockY * scale;
            canvas.drawRect(x - 3 * density, y - 3 * density, x + 3 * density, y + 3 * density, fill);
        }
        if (pose != null && pose.isKnown() && levelId.equals(pose.level)) {
            drawRobot(canvas, left + (float) pose.x * scale, bottom - (float) pose.y * scale, scale);
        }
    }

    private int colorOf(String kind) {
        switch (kind) {
            case "circulation":
            case "lift":
            case "stairs":
                return R.color.map_circulation;
            case "outdoor":
            case "technical":
                return R.color.rail;
            default:
                return R.color.band_idle;
        }
    }

    private void outlinePlace(MapPlan.Place place, float left, float bottom, float scale) {
        path.reset();
        for (int corner = 0; corner < place.xs.length; corner++) {
            float x = left + (float) place.xs[corner] * scale;
            float y = bottom - (float) place.ys[corner] * scale;
            if (corner == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
    }

    /** Written only where it fits inside the room, so that the small ones stay clean. */
    private void drawName(Canvas canvas, MapPlan.Place place, float left, float bottom, float scale) {
        double minX = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int corner = 0; corner < place.xs.length; corner++) {
            minX = Math.min(minX, place.xs[corner]);
            maxX = Math.max(maxX, place.xs[corner]);
            minY = Math.min(minY, place.ys[corner]);
            maxY = Math.max(maxY, place.ys[corner]);
        }
        name.getTextBounds(place.name, 0, place.name.length(), text);
        boolean fits = text.width() < (maxX - minX) * scale * 0.9 && text.height() * 1.5 < (maxY - minY) * scale;
        if (fits) {
            canvas.drawText(place.name, left + (float) ((minX + maxX) / 2) * scale,
                    bottom - (float) ((minY + maxY) / 2) * scale + text.height() / 2f, name);
        }
    }

    private void drawRobot(Canvas canvas, float x, float y, float scale) {
        double haloMeters = HALO_SURE_M + (1 - Math.max(0, Math.min(1, pose.confidence))) * HALO_DOUBT_M;
        robot.setStyle(Paint.Style.FILL);
        robot.setColor(getContext().getColor(R.color.charging));
        robot.setAlpha(0x40);
        canvas.drawCircle(x, y, Math.max(ARROW_DP * density, (float) haloMeters * scale), robot);
        robot.setAlpha(0xFF);
        float size = ARROW_DP * density;
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate((float) -pose.headingDegrees); // the map turns counter-clockwise, the canvas clockwise
        path.reset();
        path.moveTo(size, 0);
        path.lineTo(-size * 0.7f, size * 0.7f);
        path.lineTo(-size * 0.3f, 0);
        path.lineTo(-size * 0.7f, -size * 0.7f);
        path.close();
        canvas.drawPath(path, robot);
        canvas.restore();
    }
}
