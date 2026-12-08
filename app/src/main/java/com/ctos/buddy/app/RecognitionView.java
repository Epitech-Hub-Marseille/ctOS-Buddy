package com.ctos.buddy.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import com.ctos.buddy.link.LinkConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The recognition view on the robot screen: the camera picture, mirrored, with the identities. */
public class RecognitionView extends View {
    private final FaceOverlay overlay;
    private final List<FollowButton> buttons = new ArrayList<>();
    private Consumer<String> followListener = personId -> {
    };
    private final ProfileStyleSettings style;
    private RecognitionFrame frame;

    public RecognitionView(Context context, AttributeSet attributes) {
        super(context, attributes);
        overlay = new FaceOverlay(context);
        style = new ProfileStyleSettings(context);
    }

    void show(RecognitionFrame newFrame) {
        frame = newFrame;
        invalidate();
    }

    /** @param listener receives the id of the person whose Follow button was pressed */
    void setFollowListener(Consumer<String> listener) {
        followListener = listener;
    }

    /** Acts on the first touch: the buttons move with the faces and may be gone when the finger lifts. */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            return super.onTouchEvent(event);
        }
        for (FollowButton button : buttons) {
            if (button.bounds.contains(event.getX(), event.getY())) {
                followListener.accept(button.personId);
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        buttons.clear();
        if (frame == null || frame.picture == null && !frame.isLive) {
            return;
        }
        int pictureWidth = frame.isLive ? LinkConstants.VIDEO_WIDTH : frame.picture.getWidth();
        int pictureHeight = frame.isLive ? LinkConstants.VIDEO_HEIGHT : frame.picture.getHeight();
        float scale = Math.min((float) getWidth() / pictureWidth, (float) getHeight() / pictureHeight);
        float width = pictureWidth * scale;
        float height = pictureHeight * scale;
        float left = (getWidth() - width) / 2;
        float top = (getHeight() - height) / 2;
        overlay.chooseProfiler(style.isProfiler());
        overlay.drawOnRobot(canvas, new RectF(left, top, left + width, top + height), frame, buttons);
    }
}
