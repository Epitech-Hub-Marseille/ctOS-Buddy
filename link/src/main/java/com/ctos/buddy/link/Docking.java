package com.ctos.buddy.link;

/** A running docking routine of the robot. */
public interface Docking {
    void stop();

    interface Listener {
        /** The routine ran to its end on its own. */
        void onFinished();

        void onFailed(String reason);
    }
}
