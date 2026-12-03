package com.ctos.buddy.app;

/** Hands the wide angle camera over between the Vision service and this app. */
interface CameraSource {
    /** Asks the Vision service to let go of the camera and waits a moment for its answer. */
    void releaseCamera() throws InterruptedException;

    void restoreCamera();
}
