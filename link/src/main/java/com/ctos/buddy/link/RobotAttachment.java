package com.ctos.buddy.link;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Decides when an activity hands the robot to the link service: from the moment the SDK is ready
 * until the activity pauses, and again when it resumes. The SDK only repeats its ready call after a
 * stop and start, so a pause followed directly by a resume has to be handled here.
 *
 * <p>Call from the activity's thread only.
 *
 * @param <T> the robot object, built anew for every attachment because BuddyOS may have reset the
 *            motors in between
 */
public final class RobotAttachment<T> {
    private final Supplier<T> factory;
    private final Consumer<T> attach;
    private final Runnable detach;
    private boolean isSdkReady;
    private boolean isAttached;

    public RobotAttachment(Supplier<T> factory, Consumer<T> attach, Runnable detach) {
        this.factory = factory;
        this.attach = attach;
        this.detach = detach;
    }

    public void onSdkReady() {
        isSdkReady = true;
        attachNewRobot();
    }

    public void onResume() {
        if (isSdkReady && !isAttached) {
            attachNewRobot();
        }
    }

    public void onPause() {
        isAttached = false;
        detach.run();
    }

    private void attachNewRobot() {
        isAttached = true;
        attach.accept(factory.get());
    }
}
