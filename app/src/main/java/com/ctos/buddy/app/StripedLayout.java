package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import com.ctos.buddy.R;

/** A panel with thin vertical stripes, the body of the connection window. */
public class StripedLayout extends LinearLayout {
    private static final float STRIPE_SPACING_DP = 3f;
    private static final float STRIPE_WIDTH_DP = 1f;

    private final Paint stripe = new Paint();
    private final float spacing;

    public StripedLayout(Context context, AttributeSet attributes) {
        super(context, attributes);
        float density = getResources().getDisplayMetrics().density;
        spacing = STRIPE_SPACING_DP * density;
        stripe.setStrokeWidth(STRIPE_WIDTH_DP * density);
        stripe.setColor(context.getColor(R.color.window_stripe));
        setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (float x = spacing / 2; x < getWidth(); x += spacing) {
            canvas.drawLine(x, 0, x, getHeight(), stripe);
        }
    }
}
