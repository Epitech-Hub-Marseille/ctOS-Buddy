package com.ctos.buddy.link.people;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Test;

class PictureTakingTest {
    private final List<String> instructions = new ArrayList<>();

    /** A camera on a clock of its own: only pauses move time. */
    private static final class FakeCamera implements FaceCamera {
        private final LongFunction<FaceFraming> view;
        private long time;
        int saved;
        int refusals;

        FakeCamera(LongFunction<FaceFraming> view) {
            this.view = view;
        }

        @Override
        public FaceFraming look() {
            return view.apply(time);
        }

        @Override
        public byte[] photograph() {
            return new byte[] {1};
        }

        @Override
        public void save(String label) throws FaceException {
            if (refusals > 0) {
                refusals--;
                throw new FaceException("Saving the face failed");
            }
            saved++;
        }

        @Override
        public byte[] wholePicture() {
            return new byte[] {(byte) saved};
        }

        @Override
        public void pause(long milliseconds) {
            time += milliseconds;
        }

        @Override
        public long now() {
            return time;
        }
    }

    private LearnedFace take(FakeCamera camera) throws FaceException {
        return new PictureTaking(camera, (step, instruction, secondsLeft) -> instructions.add(instruction)).take("ppl-1");
    }

    @Test
    void takes_a_picture_for_every_pose_and_asks_for_side_views() throws FaceException {
        FakeCamera camera = new FakeCamera(time -> FaceFraming.GOOD);

        take(camera);

        assertEquals(PictureTaking.Pose.values().length, camera.saved);
        assertTrue(instructions.contains("Picture 2 of 6: Turn your head a little to your left"), instructions.toString());
        assertTrue(instructions.contains("Picture 3 of 6: Turn your head a little to your right"), instructions.toString());
    }

    @Test
    void keeps_a_whole_picture_of_every_saved_one() throws FaceException {
        FakeCamera camera = new FakeCamera(time -> FaceFraming.GOOD);

        LearnedFace face = take(camera);

        assertEquals(camera.saved, face.samples.size());
    }

    @Test
    void tries_again_when_the_vision_service_refuses_a_picture() throws FaceException {
        FakeCamera camera = new FakeCamera(time -> FaceFraming.GOOD);
        camera.refusals = 2;

        take(camera);

        assertEquals(PictureTaking.Pose.values().length, camera.saved);
    }

    @Test
    void gives_up_when_no_front_picture_can_be_taken() {
        FakeCamera camera = new FakeCamera(time -> FaceFraming.NOBODY);

        FaceException failure = assertThrows(FaceException.class, () -> take(camera));

        assertTrue(failure.getMessage().startsWith("Time ran out"), failure.getMessage());
        assertEquals(0, camera.saved);
    }

    @Test
    void fails_with_too_few_pictures() {
        long frontOnly = PictureTaking.STEP_BACK_MS + 1;
        FakeCamera camera = new FakeCamera(time -> time < frontOnly ? FaceFraming.GOOD : FaceFraming.NOBODY);

        FaceException failure = assertThrows(FaceException.class, () -> take(camera));

        assertTrue(failure.getMessage().startsWith("Only 1 of 6"), failure.getMessage());
    }
}
