package com.ctos.buddy.link.follow;

import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;
import com.ctos.buddy.link.people.Person;

/** Faces, bodies and sensor readings for the follow tests. */
final class Scene {
    static final String ADA = "ppl-00000000000a";
    static final String BOB = "ppl-00000000000b";
    static final Person ADA_PERSON = new Person(ADA, "Ada", "admin", Long.MAX_VALUE);
    static final Person BOB_PERSON = new Person(BOB, "Bob", "normal", Long.MAX_VALUE);
    /** A face straight ahead and far enough that the robot has to come closer. */
    static final FaceBox FAR_FACE = new FaceBox(0.47f, 0.20f, 0.53f, 0.28f);
    static final FaceBox BODY = new FaceBox(0.40f, 0.18f, 0.60f, 0.90f);
    static final FaceBox BODY_A_STEP_ON = new FaceBox(0.43f, 0.18f, 0.63f, 0.90f);
    static final FaceBox OTHER_BODY = new FaceBox(0.48f, 0.18f, 0.68f, 0.90f);
    static final FaceBox BODY_FAR_RIGHT = new FaceBox(0.78f, 0.18f, 0.98f, 0.90f);
    private static final int FLOOR = 100;

    private Scene() {
    }

    static FaceTag matched(FaceBox box, Person person) {
        return new FaceTag(box, person, true);
    }

    static FloorReading[] floor(int distance) {
        FloorReading[] readings = new FloorReading[7];
        for (int index = 0; index < readings.length; index++) {
            readings[index] = new FloorReading(distance, false, false);
        }
        return readings;
    }

    static Surroundings clear() {
        return ahead(0);
    }

    /** Something straight ahead at this distance, 0 for nothing. */
    static Surroundings ahead(int millimeters) {
        return new Surroundings(new int[] {0, millimeters, 0, 0, 0}, floor(FLOOR), false);
    }
}
