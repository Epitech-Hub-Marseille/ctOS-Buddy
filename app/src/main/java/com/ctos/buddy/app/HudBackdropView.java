package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import com.ctos.buddy.R;

/**
 * The backdrop of the emergency screens: a faint grid, scan lines, and a bracket in each corner, like the
 * viewfinder of the ctOS mark. It is drawn once and does not move.
 */
public class HudBackdropView extends View {
    private final Paint grid = new Paint();
    private final Paint scan = new Paint();
    private final Paint bracket = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint();
    private final Paint ruler = new Paint();
    private final Paint frameLine = new Paint();
    private final float density;

    public HudBackdropView(Context context, AttributeSet attributes) {
        super(context, attributes);
        density = context.getResources().getDisplayMetrics().density;
        int red = context.getColor(R.color.emergency_red);
        grid.setColor((red & 0x00FFFFFF) | 0x14000000);
        grid.setStrokeWidth(density);
        scan.setColor(0x14000000);
        scan.setStrokeWidth(density);
        ruler.setColor((red & 0x00FFFFFF) | 0x99000000);
        ruler.setStrokeWidth(density);
        frameLine.setColor((red & 0x00FFFFFF) | 0x33000000);
        frameLine.setStyle(Paint.Style.STROKE);
        frameLine.setStrokeWidth(density);
        bracket.setColor(red);
        bracket.setStrokeWidth(2.5f * density);
        bracket.setStyle(Paint.Style.STROKE);
        bracket.setStrokeCap(Paint.Cap.SQUARE);
    }

    /** The backdrop takes the size of what is in front of it and asks for none of its own, or a band would fill the screen. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthSpec) : 0;
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) : 0;
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        float cell = 32 * density;
        for (float x = cell; x < width; x += cell) {
            canvas.drawLine(x, 0, x, height, grid);
        }
        for (float y = cell; y < height; y += cell) {
            canvas.drawLine(0, y, width, y, grid);
        }
        for (float y = 0; y < height; y += 3 * density) {
            canvas.drawLine(0, y, width, y, scan);
        }
        // A red glow along the top and the bottom edge, a ruler down both sides and a thin frame inside the brackets.
        int red = getContext().getColor(R.color.emergency_red);
        glow.setShader(new LinearGradient(0, 0, 0, 56 * density, (red & 0x00FFFFFF) | 0x55000000, red & 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, 56 * density, glow);
        glow.setShader(new LinearGradient(0, height, 0, height - 56 * density, (red & 0x00FFFFFF) | 0x55000000, red & 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, height - 56 * density, width, height, glow);
        for (float y = 40 * density; y < height - 40 * density; y += 8 * density) {
            float tick = ((int) (y / (8 * density)) % 5 == 0) ? 9 * density : 4 * density;
            canvas.drawLine(0, y, tick, y, ruler);
            canvas.drawLine(width, y, width - tick, y, ruler);
        }
        canvas.drawRect(5 * density, 5 * density, width - 5 * density, height - 5 * density, frameLine);
        float inset = 8 * density;
        float arm = 22 * density;
        corner(canvas, inset, inset, arm, arm);
        corner(canvas, width - inset, inset, -arm, arm);
        corner(canvas, inset, height - inset, arm, -arm);
        corner(canvas, width - inset, height - inset, -arm, -arm);
    }

    private void corner(Canvas canvas, float x, float y, float dx, float dy) {
        canvas.drawLine(x, y, x + dx, y, bracket);
        canvas.drawLine(x, y, x, y + dy, bracket);
    }
}
