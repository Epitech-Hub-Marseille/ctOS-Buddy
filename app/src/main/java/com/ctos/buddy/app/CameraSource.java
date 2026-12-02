package com.ctos.buddy.app;

import android.graphics.Bitmap;

/** Camera access, kept apart from RobotActions because it needs Android types. */
interface CameraSource {
    /** Latest wide angle camera image, or null when the camera is not available. */
    Bitmap captureFrame();
}
