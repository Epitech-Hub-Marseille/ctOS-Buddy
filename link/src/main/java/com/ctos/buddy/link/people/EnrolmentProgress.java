package com.ctos.buddy.link.people;

import java.util.ArrayList;
import java.util.List;

/** Where an accepted enrolment stands, with what the robot tells the person in front of it. */
public final class EnrolmentProgress {
    /** The steps shown on the screen, in order. */
    public enum Step {
        CONSENT("Your consent"),
        CAMERA("Starting the camera"),
        FACE("Taking your pictures"),
        SAVE("Saving your face");

        private final String label;

        Step(String label) {
            this.label = label;
        }
    }

    public enum State { RUNNING, DONE, FAILED }

    public final String name;
    public final Step step;
    public final State state;
    /** What the robot is doing, or what the person has to do now. */
    public final String instruction;
    /** Time left for the current step, 0 when there is no limit to show. */
    public final int secondsLeft;

    private EnrolmentProgress(String name, Step step, State state, String instruction, int secondsLeft) {
        this.name = name;
        this.step = step;
        this.state = state;
        this.instruction = instruction;
        this.secondsLeft = secondsLeft;
    }

    static EnrolmentProgress running(String name, Step step, String instruction, int secondsLeft) {
        return new EnrolmentProgress(name, step, State.RUNNING, instruction, secondsLeft);
    }

    EnrolmentProgress done() {
        return new EnrolmentProgress(name, Step.SAVE, State.DONE, "Done. I can recognise you now", 0);
    }

    /** Keeps the step that was reached, so the screen shows where it went wrong. */
    EnrolmentProgress failed(String reason) {
        return new EnrolmentProgress(name, step, State.FAILED, reason + ". Nothing was saved", 0);
    }

    public boolean isOver() {
        return state != State.RUNNING;
    }

    /** One line per step, for example "[ OK ] Your consent" or "[ >> ] Finding your face". */
    public List<String> checklist() {
        List<String> lines = new ArrayList<>();
        for (Step each : Step.values()) {
            lines.add(mark(each) + " " + (each.ordinal() + 1) + ". " + each.label);
        }
        return lines;
    }

    private String mark(Step each) {
        if (state == State.DONE || each.ordinal() < step.ordinal()) {
            return "[ OK ]";
        }
        if (each != step) {
            return "[    ]";
        }
        return state == State.FAILED ? "[ !! ]" : "[ >> ]";
    }
}
