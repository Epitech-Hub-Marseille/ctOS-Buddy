package com.ctos.buddy.link.follow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ctos.buddy.link.people.FaceBox;
import org.junit.jupiter.api.Test;

class SteeringTest {
    @Test
    void turns_towards_a_person_to_the_side_before_driving() {
        double bearing = CameraView.fromBody(new FaceBox(0.80f, 0.2f, 1.0f, 0.9f)).bearingDegrees;

        assertTrue(bearing > 0, "to the right");
        assertTrue(Steering.angular(bearing) < 0, "turns right");
        assertEquals(0, Steering.linear(bearing, 3));
    }

    @Test
    void stays_put_at_the_kept_distance_and_never_drives_backwards() {
        assertEquals(0, Steering.linear(0, Steering.KEPT_DISTANCE_METERS));
        assertEquals(0, Steering.linear(0, 0.3));
    }

    @Test
    void stays_within_its_own_speed_limits() {
        assertEquals(Steering.MAX_LINEAR, Steering.linear(0, 10));
        assertEquals(Steering.MAX_ANGULAR, Steering.angular(-90));
    }

    @Test
    void estimates_a_smaller_face_as_further_away() {
        double near = CameraView.fromFace(new FaceBox(0.4f, 0.2f, 0.6f, 0.5f)).distanceMeters;

        assertTrue(CameraView.fromFace(Scene.FAR_FACE).distanceMeters > near);
    }
}
