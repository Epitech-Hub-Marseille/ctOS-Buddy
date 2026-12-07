package com.ctos.buddy.link.follow;

import static com.ctos.buddy.link.follow.Scene.ADA;
import static com.ctos.buddy.link.follow.Scene.ADA_PERSON;
import static com.ctos.buddy.link.follow.Scene.BODY;
import static com.ctos.buddy.link.follow.Scene.BODY_A_STEP_ON;
import static com.ctos.buddy.link.follow.Scene.FAR_FACE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceTag;
import java.util.List;
import org.junit.jupiter.api.Test;

class TargetLockTest {
    private static final long PICTURE_MS = 500;

    private final TargetLock lock = new TargetLock(ADA);

    private void lockOn() {
        for (int look = 0; look < TargetLock.MATCHES_TO_LOCK; look++) {
            lock.find(List.of(Scene.matched(FAR_FACE, ADA_PERSON)), List.of(BODY), 0, look * PICTURE_MS);
        }
    }

    private Target seeBodies(long now, FaceBox... bodies) {
        return lock.find(List.of(), List.of(bodies), 0, now);
    }

    @Test
    void follows_the_body_when_the_face_turns_away() {
        lockOn();

        Target target = seeBodies(1_000, BODY_A_STEP_ON);

        assertEquals(BODY_A_STEP_ON, target.box);
    }

    @Test
    void keeps_hold_of_a_body_that_moved_a_stride() {
        lockOn();

        assertNotNull(seeBodies(1_000, Scene.BODY_A_STRIDE_ON));
    }

    @Test
    void keeps_the_body_when_somebody_at_another_distance_crosses_it() {
        lockOn();

        Target target = seeBodies(1_000, Scene.DISTANT_BODY, BODY_A_STEP_ON);

        assertEquals(BODY_A_STEP_ON, target.box);
    }

    @Test
    void keeps_the_body_when_it_is_missed_in_a_picture_of_the_face() {
        lockOn();

        lock.find(List.of(Scene.matched(FAR_FACE, ADA_PERSON)), List.of(), 0, 1_000);

        assertNotNull(seeBodies(1_500, BODY));
    }

    @Test
    void never_takes_a_body_without_having_matched_the_face() {
        assertNull(seeBodies(0, BODY));
    }

    @Test
    void does_not_take_a_stranger_for_the_person() {
        assertNull(lock.find(List.of(new FaceTag(FAR_FACE, null, false)), List.of(BODY), 0, 0));
    }

    @Test
    void gives_the_body_up_when_another_one_crosses_it() {
        lockOn();

        assertNull(seeBodies(1_000, BODY, Scene.OTHER_BODY));
        assertNull(seeBodies(1_500, BODY));
    }

    @Test
    void gives_the_body_up_when_it_shows_another_known_face() {
        lockOn();

        assertNull(lock.find(List.of(Scene.matched(FAR_FACE, Scene.BOB_PERSON)), List.of(BODY), 0, 1_000));
        assertNull(seeBodies(1_500, BODY));
    }

    @Test
    void does_not_jump_to_a_body_somewhere_else() {
        lockOn();

        assertNull(seeBodies(1_000, Scene.BODY_FAR_RIGHT));
    }

    @Test
    void picks_the_body_up_again_after_a_short_gap_only() {
        lockOn();

        assertNull(seeBodies(1_000));
        assertNotNull(seeBodies(1_500, BODY));
        assertNull(seeBodies(1_500 + TargetLock.BODY_GAP_MS + 1));
        assertNull(seeBodies(1_500 + TargetLock.BODY_GAP_MS + 2, BODY));
    }

    @Test
    void stops_trusting_the_body_when_the_face_stays_hidden() {
        lockOn();
        long now = PICTURE_MS;
        while (now + PICTURE_MS <= PICTURE_MS + TargetLock.BODY_ONLY_MS) {
            now += PICTURE_MS;
            assertNotNull(seeBodies(now, BODY));
        }

        assertNull(seeBodies(now + PICTURE_MS, BODY));
    }

    @Test
    void expects_the_body_further_right_after_turning_left() {
        lockOn();
        double turned = 0.38 * CameraView.HORIZONTAL_FIELD_DEGREES;

        assertNotNull(lock.find(List.of(), List.of(Scene.BODY_FAR_RIGHT), turned, 1_000));
    }
}
