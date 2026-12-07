package com.ctos.buddy.link.follow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ctos.buddy.link.people.FaceBox;
import org.junit.jupiter.api.Test;

class SteeringTest {
    @Test
    void turns_towards_a_person_to_the_side_before_driving() {
        double bearing = CameraView.fromBody(new FaceBox(0.80f, 0.2f, 1.0f, 0.9f)).bearingDegrees;

        assertTrue(bearing > 0, "to the right");
        assertTrue(Steering.angular(bearing) < 0, "turns right");
        assertTrue(Steering.mustPivot(bearing, false));
    }

    @Test
    void stays_put_at_the_kept_distance_and_never_drives_backwards() {
        assertEquals(0, Steering.linear(Steering.KEPT_DISTANCE_METERS));
        assertEquals(0, Steering.linear(0.3));
    }

    @Test
    void stays_within_its_own_speed_limits() {
        assertEquals(Steering.MAX_LINEAR, Steering.linear(10));
        assertEquals(Steering.MAX_ANGULAR, Steering.angular(-90));
    }

    @Test
    void keeps_turning_on_the_spot_until_nearly_facing_the_person() {
        assertFalse(Steering.mustPivot(9, false));
        assertTrue(Steering.mustPivot(15, false));
        assertTrue(Steering.mustPivot(-9, true));
        assertFalse(Steering.mustPivot(5.5, true));
        assertEquals(-Steering.MIN_PIVOT_ANGULAR, Steering.pivotAngular(8));
    }

    @Test
    void estimates_a_smaller_face_as_further_away() {
        double near = CameraView.fromFace(new FaceBox(0.4f, 0.2f, 0.6f, 0.5f)).distanceMeters;

        assertTrue(CameraView.fromFace(Scene.FAR_FACE).distanceMeters > near);
    }

    @Test
    void turns_harder_for_a_person_near_the_edge_of_the_picture() {
        double inside = Math.abs(Steering.angular(9)) / Math.toRadians(9);
        double edge = Math.abs(Steering.angular(20)) / Math.toRadians(20);

        assertTrue(edge > 1.5 * inside, "per radian: " + inside + " inside, " + edge + " at the edge");
        assertEquals(-Steering.angular(28), Steering.angular(-28));
    }
}
