package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** The recognition view on the robot screen: the camera picture, mirrored, with the identities. */
public class RecognitionView extends View {
    private final FaceOverlay overlay;
    private RecognitionFrame frame;

    public RecognitionView(Context context, AttributeSet attributes) {
        super(context, attributes);
        overlay = new FaceOverlay(context);
    }

    void show(RecognitionFrame newFrame) {
        frame = newFrame;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (frame == null || frame.picture == null) {
            return;
        }
        float scale = Math.min((float) getWidth() / frame.picture.getWidth(), (float) getHeight() / frame.picture.getHeight());
        float width = frame.picture.getWidth() * scale;
        float height = frame.picture.getHeight() * scale;
        float left = (getWidth() - width) / 2;
        float top = (getHeight() - height) / 2;
        overlay.draw(canvas, new RectF(left, top, left + width, top + height), frame, true);
    }
}
