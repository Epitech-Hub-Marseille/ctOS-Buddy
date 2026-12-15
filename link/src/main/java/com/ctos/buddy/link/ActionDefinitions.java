package com.ctos.buddy.link;

import com.ctos.buddy.link.sound.SoundMode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * The action list reported in capabilities.report. The console builds a form for every "order" from
 * this list; "direct" actions are live controls that need a widget on the device page. The first four
 * actions keep the names and limits of the Buddy simulator in ctos-server, the others exist only here.
 */
public final class ActionDefinitions {
    public static final String PROTOCOL = "buddy.v1";
    public static final String MODEL = "Buddy";

    public static final String SPEAK = "speak";
    public static final String SET_MOOD = "set_mood";
    public static final String MOVE_TO = "move_to";
    public static final String DRIVE = "drive";
    public static final String MOVE_HEAD = "move_head";
    public static final String HEAD = "head";
    public static final String SET_LEDS = "set_leds";
    public static final String LEDS_OFF = "leds_off";
    public static final String SET_VOLUME = "set_volume";
    public static final String ZOOM = "zoom";
    public static final String STOP = "stop";
    public static final String RETURN_TO_BASE = "return_to_base";
    public static final String SET_AUTOPARK = "set_autopark";
    public static final String HANG_UP = "hang_up";
    public static final String FOLLOW_ROUTE = "follow_route";
    public static final String SET_POSE = "set_pose";
    public static final String SET_DOCK_POSE = "set_dock_pose";
    public static final String IDENTIFY_PEOPLE = "identify_people";
    public static final String RECOGNITION_VIEW = "recognition_view";
    public static final String FOLLOW_PERSON = "follow_person";
    public static final String FOLLOW = "follow";
    public static final String KEEP = "keep";
    public static final String SET_SOUNDS = "set_sounds";
    public static final String SET_PROFILE_STYLE = "set_profile_style";
    public static final String CARD = "card";
    public static final String PROFILER = "profiler";
    public static final String ON = "on";
    public static final String OFF = "off";

    public static final double MAX_MOVE_METERS = 5;
    public static final double MAX_TURN_DEGREES = 180;
    public static final double MAX_LINEAR_SPEED = 0.5;
    public static final double MAX_ANGULAR_SPEED = 1.0;
    public static final double MAX_MAP_METERS = 2_000;

    /** Head angles from the user guide. "Yaw" is the No axis, "pitch" the Yes axis. */
    public static final double MAX_HEAD_YAW_DEG = 90;
    public static final double MIN_HEAD_PITCH_DEG = -35;
    public static final double MAX_HEAD_PITCH_DEG = 45;
    /** Live head speeds, kept well under what the motors allow (140 and 49.2 degrees a second). */
    public static final double MAX_HEAD_YAW_SPEED = 60;
    public static final double MAX_HEAD_PITCH_SPEED = 30;

    public static final int MAX_VOLUME_PERCENT = 300;
    public static final int MIN_BLINK_MS = 100;
    public static final int MAX_BLINK_MS = 5_000;
    public static final int DEFAULT_BLINK_MS = 1_000;

    static final String[] MOODS = {"neutral", "happy", "sad", "surprised", "sleepy", "angry", "grumpy",
            "scared", "sick", "thinking", "listening", "love"};

    private ActionDefinitions() {
    }

    public static JsonArray buddyActions() {
        JsonArray actions = new JsonArray();
        actions.add(action(SPEAK, "Speak", "Say a sentence out loud", "order",
                param("text", "string", true, "Sentence to say", null, null)));
        actions.add(action(SET_MOOD, "Set mood", "Change the facial expression", "order",
                enumParam("mood", "Target mood", MOODS)));
        actions.add(action(MOVE_TO, "Move to", "Go to a position relative to the current one", "order",
                param("forwardM", "number", true, "Meters forward", -MAX_MOVE_METERS, MAX_MOVE_METERS),
                param("turnDeg", "number", false, "Rotation in degrees", -MAX_TURN_DEGREES, MAX_TURN_DEGREES)));
        actions.add(action(DRIVE, "Drive", "Live base control, send repeatedly", "direct",
                param("linear", "number", true, "Speed in m/s", -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED),
                param("angular", "number", true, "Turn rate in rad/s", -MAX_ANGULAR_SPEED, MAX_ANGULAR_SPEED)));
        addHeadActions(actions);
        addLedActions(actions);
        actions.add(action(SET_VOLUME, "Set volume", "Volume of the robot's speech", "order",
                param("percent", "number", true, "Percent, 100 is normal", 0.0, (double) MAX_VOLUME_PERCENT)));
        actions.add(action(ZOOM, "Camera zoom", "Digital zoom on the centre of the camera picture", "direct",
                param("level", "number", true, "Magnification", CameraZoom.MIN_LEVEL, CameraZoom.MAX_LEVEL)));
        actions.add(action(STOP, "Stop", "Stop the wheels, the head, speech, a phone call and a return to base", "direct"));
        addParkingActions(actions);
        actions.add(action(IDENTIFY_PEOPLE, "Identify people", "Look through the camera and name the enrolled people it sees", "order"));
        actions.add(action(RECOGNITION_VIEW, "Recognition view",
                "Live camera on the robot and in the console with enrolled people named", "direct",
                enumParam("mode", "Recognition view", ON, OFF)));
        addFollowActions(actions);
        actions.add(action(SET_SOUNDS, "Robot sounds", "Announcements and effects the robot plays on its own", "order",
                enumParam("mode", "What may be heard",
                        SoundMode.ALL.word, SoundMode.EFFECTS.word, SoundMode.OFF.word)));
        actions.add(action(SET_PROFILE_STYLE, "Profile style", "How the robot shows a recognised person", "order",
                enumParam("style", "Card, or profiler strips", CARD, PROFILER)));
        actions.add(action(HANG_UP, "Hang up", "Decline or end the phone call", "direct"));
        addNavigationActions(actions);
        return actions;
    }

    /** Built from the map of the building, which the server owns (decision 0025 of ctos-api-contract). */
    private static void addNavigationActions(JsonArray actions) {
        actions.add(action(FOLLOW_ROUTE, "Follow a route",
                "Drive the points of a route on the map of the building, only stop works meanwhile. Telemetry tells how it goes", "order",
                param("routeId", "string", true, "Chosen by the server to follow this run", null, null),
                param("level", "string", true, "Level of the map the points are on", null, null),
                param("waypoints", "string", true, "Points in metres of the level, x,y separated by ;", null, null)));
        actions.add(action(SET_POSE, "Set position", "Say where the robot stands on the map of the building", "order",
                param("level", "string", true, "Level of the map", null, null),
                param("x", "number", true, "Metres", -MAX_MAP_METERS, MAX_MAP_METERS),
                param("y", "number", true, "Metres", -MAX_MAP_METERS, MAX_MAP_METERS),
                param("headingDeg", "number", true, "Degrees, 0 along x, positive counter-clockwise", -360.0, 360.0)));
        actions.add(action(SET_DOCK_POSE, "Set station position", "Where the charging station is on the map, the robot is there while it charges", "order",
                param("level", "string", true, "Level of the map", null, null),
                param("x", "number", true, "Metres", -MAX_MAP_METERS, MAX_MAP_METERS),
                param("y", "number", true, "Metres", -MAX_MAP_METERS, MAX_MAP_METERS),
                param("headingDeg", "number", true, "Degrees the robot faces on the station", -360.0, 360.0)));
    }

    private static void addFollowActions(JsonArray actions) {
        actions.add(action(FOLLOW_PERSON, "Follow a person",
                "Follow an enrolled person while the operator supervises, needs the camera watched", "order",
                param("personId", "string", true, "Id of the person in ctZNOS", null, null),
                param("session", "string", true, "Chosen by the console to supervise this run", null, null)));
        actions.add(action(FOLLOW, "Following", "Keep following or stop, keep has to be sent twice a second", "direct",
                enumParam("mode", "Following", KEEP, OFF),
                param("session", "string", true, "Of the run that was started", null, null)));
    }

    private static void addParkingActions(JsonArray actions) {
        actions.add(action(RETURN_TO_BASE, "Return to base", "Drive to the charging station and park, only stop works until then", "order"));
        actions.add(action(SET_AUTOPARK, "Automatic parking", "Return to base by itself when idle and low", "order",
                enumParam("mode", "Automatic return", ON, OFF),
                param("batteryPercent", "number", true, "Return below this battery level",
                        (double) AutoPark.MIN_THRESHOLD_PERCENT, (double) AutoPark.MAX_THRESHOLD_PERCENT)));
    }

    private static void addHeadActions(JsonArray actions) {
        actions.add(action(MOVE_HEAD, "Move head", "Turn the head to an angle", "order",
                param("yawDeg", "number", false, "Left or right angle", -MAX_HEAD_YAW_DEG, MAX_HEAD_YAW_DEG),
                param("pitchDeg", "number", false, "Down or up angle", MIN_HEAD_PITCH_DEG, MAX_HEAD_PITCH_DEG)));
        actions.add(action(HEAD, "Head", "Live neck control, send repeatedly", "direct",
                param("yawSpeed", "number", true, "Degrees a second, positive looks right",
                        -MAX_HEAD_YAW_SPEED, MAX_HEAD_YAW_SPEED),
                param("pitchSpeed", "number", true, "Degrees a second, positive looks up",
                        -MAX_HEAD_PITCH_SPEED, MAX_HEAD_PITCH_SPEED)));
    }

    private static void addLedActions(JsonArray actions) {
        actions.add(action(SET_LEDS, "Set lights", "Colour the shoulder and heart LEDs", "order",
                enumParam("target", "Which LEDs", LedRequest.TARGETS),
                enumParam("color", "Colour", LedRequest.colorNames()),
                enumParam("effect", "fade only works on all", LedRequest.EFFECTS),
                param("periodMs", "number", false, "Period of blink or fade",
                        (double) MIN_BLINK_MS, (double) MAX_BLINK_MS)));
        actions.add(action(LEDS_OFF, "Lights off", "Switch every LED off", "order"));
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
