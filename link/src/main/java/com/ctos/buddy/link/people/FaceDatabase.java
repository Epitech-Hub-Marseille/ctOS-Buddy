package com.ctos.buddy.link.people;

import java.util.List;

/** The faces saved on the robot and the camera that fills and searches them. Calls block. */
public interface FaceDatabase {
    /** Told what an enrolment is doing, so the person in front of the robot can follow. */
    interface Guide {
        /** @param secondsLeft time left for this, 0 when there is no limit to show */
        void show(EnrolmentProgress.Step step, String instruction, int secondsLeft);
    }

    /** Labels of the saved faces, one per face, in the order of the database. */
    List<String> labels() throws FaceException;

    /** @param index position of the face in labels() */
    void forget(int index, String label) throws FaceException;

    /** Saves the face of the only person in front of the camera under this label. */
    LearnedFace learn(String label, Guide guide) throws FaceException;

    /** The faces in front of the camera, empty when there is nobody. */
    List<Sighting> look() throws FaceException;
}
