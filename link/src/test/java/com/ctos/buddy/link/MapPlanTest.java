package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.ctos.buddy.link.nav.MapPlan;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class MapPlanTest {
    private static JsonObject frame(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static final String PLAN = "{\"version\":3,\"levels\":["
            + "{\"id\":\"L1\",\"name\":\"1er\",\"order\":1,\"width\":20,\"height\":10},"
            + "{\"id\":\"G\",\"name\":\"Rez\",\"order\":0,\"width\":30,\"height\":20}],"
            + "\"places\":[{\"id\":\"hall\",\"name\":\"Hall\",\"kind\":\"room\",\"levelId\":\"G\",\"polygon\":[[0,0],[10,0],[10,10],[0,10]]},"
            + "{\"id\":\"desk\",\"name\":\"Desk\",\"kind\":\"room\",\"levelId\":\"G\",\"polygon\":[[2,2],[4,2],[4,4],[2,4]]},"
            + "{\"id\":\"bad\",\"name\":\"Bad\",\"kind\":\"room\",\"levelId\":\"G\",\"polygon\":[[0,0],[1,1]]}],"
            + "\"dock\":{\"levelId\":\"G\",\"x\":1.5,\"y\":2}}";

    @Test
    void reads_levels_in_floor_order_and_leaves_out_what_cannot_be_read() {
        MapPlan plan = MapPlan.parse(frame(PLAN));

        assertEquals("G", plan.levels.get(0).id);
        assertEquals(2, plan.places.size());
        assertEquals(1.5, plan.dockX, 0);
        assertEquals("G", plan.dockLevel);
    }

    @Test
    void finds_the_smallest_place_around_a_position() {
        MapPlan plan = MapPlan.parse(frame(PLAN));

        assertEquals("desk", plan.placeAt("G", 3, 3).id);
        assertEquals("hall", plan.placeAt("G", 8, 8).id);
        assertNull(plan.placeAt("G", 20, 20));
        assertNull(plan.placeAt("L1", 3, 3));
    }

    @Test
    void is_null_without_a_level() {
        assertNull(MapPlan.parse(frame("{\"levels\":[],\"places\":[]}")));
    }
}
