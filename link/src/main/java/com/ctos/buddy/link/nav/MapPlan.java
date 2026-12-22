package com.ctos.buddy.link.nav;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The building as the server sends it for the screen (map.plan): levels and the outlines of their
 * places, in metres of the level. Lengths grow to the right (x) and upwards (y) from the bottom left.
 * Read leniently: a place that cannot be read is left out, the rest of the map still shows.
 */
public final class MapPlan {
    public static final class Level {
        public final String id;
        public final String name;
        public final int order;
        public final double width;
        public final double height;

        Level(String id, String name, int order, double width, double height) {
            this.id = id;
            this.name = name;
            this.order = order;
            this.width = width;
            this.height = height;
        }
    }

    public static final class Place {
        public final String id;
        public final String name;
        public final String kind;
        public final String levelId;
        /** Corners of the outline, x and y in metres. */
        public final double[] xs;
        public final double[] ys;

        Place(String id, String name, String kind, String levelId, double[] xs, double[] ys) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.levelId = levelId;
            this.xs = xs;
            this.ys = ys;
        }

        /** Even-odd test: whether the point lies inside the outline. */
        public boolean contains(double x, double y) {
            boolean isInside = false;
            for (int current = 0, previous = xs.length - 1; current < xs.length; previous = current++) {
                boolean crosses = (ys[current] > y) != (ys[previous] > y)
                        && x < (xs[previous] - xs[current]) * (y - ys[current]) / (ys[previous] - ys[current]) + xs[current];
                if (crosses) {
                    isInside = !isInside;
                }
            }
            return isInside;
        }
    }

    public final int version;
    public final List<Level> levels;
    public final List<Place> places;
    /** Where the charging station is, null when the server does not know. */
    public final String dockLevel;
    public final double dockX;
    public final double dockY;

    private MapPlan(int version, List<Level> levels, List<Place> places, String dockLevel, double dockX, double dockY) {
        this.version = version;
        this.levels = Collections.unmodifiableList(levels);
        this.places = Collections.unmodifiableList(places);
        this.dockLevel = dockLevel;
        this.dockX = dockX;
        this.dockY = dockY;
    }

    /** @return null when the frame has no usable level at all */
    public static MapPlan parse(JsonObject payload) {
        List<Level> levels = new ArrayList<>();
        List<Place> places = new ArrayList<>();
        for (JsonObject level : objects(payload, "levels")) {
            try {
                levels.add(new Level(level.get("id").getAsString(), level.get("name").getAsString(), level.get("order").getAsInt(),
                        level.get("width").getAsDouble(), level.get("height").getAsDouble()));
            } catch (RuntimeException unreadable) {
                // left out
            }
        }
        for (JsonObject place : objects(payload, "places")) {
            try {
                places.add(readPlace(place));
            } catch (RuntimeException unreadable) {
                // left out
            }
        }
        if (levels.isEmpty()) {
            return null;
        }
        Collections.sort(levels, (first, second) -> Integer.compare(first.order, second.order));
        JsonObject dock = payload.has("dock") && payload.get("dock").isJsonObject() ? payload.getAsJsonObject("dock") : null;
        return new MapPlan(payload.has("version") ? payload.get("version").getAsInt() : 0, levels, places,
                dock == null ? null : dock.get("levelId").getAsString(),
                dock == null ? 0 : dock.get("x").getAsDouble(), dock == null ? 0 : dock.get("y").getAsDouble());
    }

    private static Place readPlace(JsonObject place) {
        JsonArray polygon = place.getAsJsonArray("polygon");
        if (polygon.size() < 3) {
            throw new IllegalArgumentException("no area");
        }
        double[] xs = new double[polygon.size()];
        double[] ys = new double[polygon.size()];
        for (int index = 0; index < polygon.size(); index++) {
            JsonArray corner = polygon.get(index).getAsJsonArray();
            xs[index] = corner.get(0).getAsDouble();
            ys[index] = corner.get(1).getAsDouble();
        }
        return new Place(place.get("id").getAsString(), place.get("name").getAsString(), place.get("kind").getAsString(),
                place.get("levelId").getAsString(), xs, ys);
    }

    private static List<JsonObject> objects(JsonObject payload, String name) {
        List<JsonObject> found = new ArrayList<>();
        JsonElement list = payload.get(name);
        if (list != null && list.isJsonArray()) {
            for (JsonElement entry : list.getAsJsonArray()) {
                if (entry.isJsonObject()) {
                    found.add(entry.getAsJsonObject());
                }
            }
        }
        return found;
    }

    public Level level(String id) {
        for (Level level : levels) {
            if (level.id.equals(id)) {
                return level;
            }
        }
        return null;
    }

    public List<Place> placesOn(String levelId) {
        List<Place> found = new ArrayList<>();
        for (Place place : places) {
            if (place.levelId.equals(levelId)) {
                found.add(place);
            }
        }
        return found;
    }

    /** The smallest place of the level whose outline holds the point, null in the corridors between. */
    public Place placeAt(String levelId, double x, double y) {
        Place best = null;
        double bestArea = Double.MAX_VALUE;
        for (Place place : placesOn(levelId)) {
            if (place.contains(x, y) && area(place) < bestArea) {
                best = place;
                bestArea = area(place);
            }
        }
        return best;
    }

    private static double area(Place place) {
        double sum = 0;
        for (int current = 0, previous = place.xs.length - 1; current < place.xs.length; previous = current++) {
            sum += place.xs[previous] * place.ys[current] - place.xs[current] * place.ys[previous];
        }
        return Math.abs(sum) / 2;
    }
}
