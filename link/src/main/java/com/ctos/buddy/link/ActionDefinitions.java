package com.ctos.buddy.link;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * The action list reported in capabilities.report. It mirrors the Buddy simulator in ctos-server
 * (buddyActions) so the console builds the same forms for the real robot.
 */
public final class ActionDefinitions {
    public static final String PROTOCOL = "buddy.v1";
    public static final String MODEL = "Buddy";

    public static final String SPEAK = "speak";
    public static final String SET_MOOD = "set_mood";
    public static final String MOVE_TO = "move_to";
    public static final String DRIVE = "drive";

    public static final double MAX_MOVE_METERS = 5;
    public static final double MAX_TURN_DEGREES = 180;
    public static final double MAX_LINEAR_SPEED = 0.5;
    public static final double MAX_ANGULAR_SPEED = 1.0;

    private ActionDefinitions() {
    }

    public static JsonArray buddyActions() {
        JsonArray actions = new JsonArray();
        actions.add(action(SPEAK, "Speak", "Say a sentence out loud", "order",
                param("text", "string", true, "Sentence to say", null, null)));
        actions.add(action(SET_MOOD, "Set mood", "Change the facial expression", "order",
                enumParam("mood", "Target mood", "happy", "sad", "surprised", "sleepy", "angry")));
        actions.add(action(MOVE_TO, "Move to", "Go to a position relative to the current one", "order",
                param("forwardM", "number", true, "Meters forward", -MAX_MOVE_METERS, MAX_MOVE_METERS),
                param("turnDeg", "number", false, "Rotation in degrees", -MAX_TURN_DEGREES, MAX_TURN_DEGREES)));
        actions.add(action(DRIVE, "Drive", "Live base control, send repeatedly", "direct",
                param("linear", "number", true, "Speed in m/s", -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED),
                param("angular", "number", true, "Turn rate in rad/s", -MAX_ANGULAR_SPEED, MAX_ANGULAR_SPEED)));
        return actions;
    }

    private static JsonObject action(String name, String label, String description, String mode, JsonObject... params) {
        JsonObject action = new JsonObject();
        action.addProperty("name", name);
        action.addProperty("label", label);
        action.addProperty("description", description);
        action.addProperty("mode", mode);
        JsonArray list = new JsonArray();
        for (JsonObject param : params) {
            list.add(param);
        }
        action.add("params", list);
        return action;
    }

    private static JsonObject param(String name, String type, boolean required, String description,
                                    Double min, Double max) {
        JsonObject param = new JsonObject();
        param.addProperty("name", name);
        param.addProperty("type", type);
        param.addProperty("required", required);
        param.addProperty("description", description);
        if (min != null) {
            param.addProperty("min", min);
        }
        if (max != null) {
            param.addProperty("max", max);
        }
        return param;
    }

    private static JsonObject enumParam(String name, String description, String... options) {
        JsonObject param = param(name, "enum", true, description, null, null);
        JsonArray list = new JsonArray();
        for (String option : options) {
            list.add(option);
        }
        param.add("options", list);
        return param;
    }
}
