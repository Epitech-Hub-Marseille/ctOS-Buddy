package com.ctos.buddy.app;

import com.ctos.buddy.link.people.CentralFaces;
import com.ctos.buddy.link.people.FaceException;
import com.ctos.buddy.link.people.FaceObservation;
import java.util.List;

/**
 * Looks at the running video: takes one picture of it and has the server recognise the faces. The
 * camera is not handed to the vision service, so the video keeps its rate.
 */
final class VideoRecognition {
    /** The camera needs a moment to open for the first picture. */
    private static final long PICTURE_TIMEOUT_MS = 2_000;

    private final CentralFaces central;

    VideoRecognition(CentralFaces central) {
        this.central = central;
    }

    /** @return the faces of one picture, or null when there was no picture or no answer */
    List<FaceObservation> look() throws FaceException {
        try {
            CameraFeed.Still still = CameraFeed.get().take(PICTURE_TIMEOUT_MS);
            if (still == null || !central.isAvailable()) {
                return null;
            }
            return central.lookAtVideo(StillPictures.toJpeg(still));
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
            throw new FaceException("Interrupted");
        }
    }
}
