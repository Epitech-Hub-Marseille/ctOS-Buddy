package com.ctos.buddy.app;

import android.graphics.Canvas;
import android.graphics.RectF;
import com.ctos.buddy.link.people.Person;

/**
 * One way of showing a recognised person beside their face. The person at the robot chooses which.
 * All sizes are asked and drawn relative to the height of the camera picture.
 */
interface CardPainter {
    float width(float pictureHeight);

    float height(Person person, float pictureHeight);

    void draw(Canvas canvas, Person person, RectF bounds, float pictureHeight);

    /** Where the Follow button goes, as left, top and width, measured from the corner of the card. */
    float[] buttonPlace(Person person, float pictureHeight);
}
