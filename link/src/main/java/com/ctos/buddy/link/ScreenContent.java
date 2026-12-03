package com.ctos.buddy.link;

/**
 * What the window of the override screen holds: the activity log, and a picture the operator may
 * have sent. A picture belongs to the control session of its sender and goes when that ends.
 *
 * @param <T> the decoded picture
 */
public final class ScreenContent<T> {
    private ControllerInfo session = ControllerInfo.none();
    private T picture;
    private boolean isPictureSelected;

    public synchronized void onController(ControllerInfo controller) {
        boolean isSameSender = controller.active && session.active && controller.userName.equals(session.userName);
        if (!isSameSender) {
            removePicture();
        }
        session = controller;
    }

    /** Shows a new picture right away. Returns false when nobody is in control, it is then dropped. */
    public synchronized boolean showPicture(T newPicture) {
        if (!session.active) {
            return false;
        }
        picture = newPicture;
        isPictureSelected = true;
        return true;
    }

    public synchronized void removePicture() {
        picture = null;
        isPictureSelected = false;
    }

    /** The person at the robot switches between the picture and the log. */
    public synchronized void select(boolean wantsPicture) {
        isPictureSelected = wantsPicture && picture != null;
    }

    /** Null when there is no picture. */
    public synchronized T picture() {
        return picture;
    }

    public synchronized boolean isPictureSelected() {
        return isPictureSelected;
    }
}
