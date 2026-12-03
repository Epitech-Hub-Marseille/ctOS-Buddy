package com.ctos.buddy.app;

import com.ctos.buddy.link.Holds;
import com.ctos.buddy.link.people.FaceException;

/** Takes the camera from the video stream while faces are looked at, with the REC dot on. */
final class CameraLoan {
    private static final long CAMERA_WAIT_MS = 5_000;

    interface Work<T> {
        T run() throws FaceException;
    }

    private CameraLoan() {
    }

    static <T> T use(CameraStreamer stream, Work<T> work) throws FaceException {
        LinkStatusStore status = LinkStatusStore.get();
        stream.hold(Holds.Reason.FACES, true);
        try {
            if (!stream.borrow(CAMERA_WAIT_MS)) {
                throw new FaceException("The video stream did not let go of the camera");
            }
            try {
                status.setFacesActive(true);
                return work.run();
            } finally {
                status.setFacesActive(false);
                stream.giveBack();
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
            throw new FaceException("Interrupted");
        } finally {
            stream.hold(Holds.Reason.FACES, false);
        }
    }
}
