package com.ctos.buddy.link;

import java.util.LinkedHashMap;
import java.util.Map;

/** A checked set_leds order, in the terms the SDK wants. */
public final class LedRequest {
    public static final String ALL = "all";
    public static final String LEFT_SHOULDER = "left_shoulder";
    public static final String RIGHT_SHOULDER = "right_shoulder";
    public static final String HEART = "heart";
    public static final String SOLID = "solid";
    public static final String BLINK = "blink";
    public static final String FADE = "fade";

    static final String[] TARGETS = {ALL, LEFT_SHOULDER, RIGHT_SHOULDER, HEART};
    static final String[] EFFECTS = {SOLID, BLINK, FADE};
    private static final Map<String, String> COLORS = new LinkedHashMap<>();

    static {
        COLORS.put("white", "#FFFFFF");
        COLORS.put("red", "#FF0000");
        COLORS.put("orange", "#FF8000");
        COLORS.put("yellow", "#FFFF00");
        COLORS.put("green", "#00FF00");
        COLORS.put("cyan", "#00FFFF");
        COLORS.put("blue", "#0000FF");
        COLORS.put("magenta", "#FF00FF");
    }

    public final String target;
    public final String hexColor;
    public final String effect;
    public final int periodMs;

    private LedRequest(String target, String hexColor, String effect, int periodMs) {
        this.target = target;
        this.hexColor = hexColor;
        this.effect = effect;
        this.periodMs = periodMs;
    }

    /** All lights in one of the console colours, without blinking. */
    public static LedRequest steady(String colorName) {
        return new LedRequest(ALL, COLORS.get(colorName), SOLID, ActionDefinitions.DEFAULT_BLINK_MS);
    }

    /** All lights dark. */
    public static LedRequest off() {
        return new LedRequest(ALL, "#000000", SOLID, ActionDefinitions.DEFAULT_BLINK_MS);
    }

    static String[] colorNames() {
        return COLORS.keySet().toArray(new String[0]);
    }

    /** @throws IllegalArgumentException with a message for the console when a value is not allowed */
    static LedRequest from(CommandRequest command) {
        String target = oneOf(command.text("target", ""), TARGETS, "target");
        String effect = oneOf(command.text("effect", ""), EFFECTS, "effect");
        String hexColor = COLORS.get(command.text("color", ""));
        if (hexColor == null) {
            throw new IllegalArgumentException("color must be one of " + String.join(", ", colorNames()));
        }
        if (effect.equals(FADE) && !target.equals(ALL)) {
            throw new IllegalArgumentException("The SDK can only fade all LEDs together");
        }
        double period = command.number("periodMs", ActionDefinitions.DEFAULT_BLINK_MS);
        if (period < ActionDefinitions.MIN_BLINK_MS || period > ActionDefinitions.MAX_BLINK_MS) {
            throw new IllegalArgumentException("periodMs must be " + ActionDefinitions.MIN_BLINK_MS
                    + " to " + ActionDefinitions.MAX_BLINK_MS);
        }
        return new LedRequest(target, hexColor, effect, (int) period);
    }

    private static String oneOf(String value, String[] allowed, String name) {
        for (String candidate : allowed) {
            if (candidate.equals(value)) {
                return value;
            }
        }
        throw new IllegalArgumentException(name + " must be one of " + String.join(", ", allowed));
    }
}
