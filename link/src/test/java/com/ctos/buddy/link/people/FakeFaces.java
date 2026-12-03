package com.ctos.buddy.link.people;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class FakeFaces implements FaceDatabase {
    final List<String> saved = new ArrayList<>();
    String problem;
    /** How many pictures an enrolment saves, also before it fails. */
    int pictures = 1;

    @Override
    public List<String> labels() {
        return new ArrayList<>(saved);
    }

    @Override
    public void forget(int index, String label) {
        if (!saved.get(index).equals(label)) {
            throw new AssertionError("Position " + index + " does not hold " + label);
        }
        saved.remove(index);
    }

    @Override
    public LearnedFace learn(String label, Guide guide) throws FaceException {
        guide.show(EnrolmentProgress.Step.FACE, FaceFraming.NOBODY.advice(), 20);
        for (int picture = 0; picture < pictures; picture++) {
            saved.add(label);
        }
        if (problem != null) {
            throw new FaceException(problem);
        }
        return new LearnedFace("face".getBytes(StandardCharsets.UTF_8), List.of(new byte[] {1}, new byte[] {2}));
    }

    @Override
    public List<Sighting> look() {
        return new ArrayList<>();
    }
}
