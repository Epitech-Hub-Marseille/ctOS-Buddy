package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.ctos.buddy.link.follow.FloorReading;
import com.ctos.buddy.link.follow.Surroundings;
import com.ctos.buddy.link.nav.FloorHazards;
import org.junit.jupiter.api.Test;

class FloorHazardsTest {
    private volatile Surroundings seen = floor(100, 100, 100);

    private static Surroundings floor(int... distances) {
        FloorReading[] readings = new FloorReading[distances.length];
        for (int index = 0; index < distances.length; index++) {
            readings[index] = new FloorReading(distances[index], false, false);
        }
        return new Surroundings(readings, false);
    }

    @Test
    void a_route_starts_on_a_floor_that_can_be_read_and_goes_on_while_it_does_not_change() {
        FloorHazards hazards = new FloorHazards(() -> seen);
        assertNull(hazards.begin());
        seen = floor(105, 98, 100);
        assertNull(hazards.stopReason());
    }

    @Test
    void a_floor_that_changes_stops_it() {
        FloorHazards hazards = new FloorHazards(() -> seen);
        hazards.begin();
        seen = floor(100, 300, 100);
        assertNotNull(hazards.stopReason());
    }

    @Test
    void it_does_not_start_without_readings() {
        seen = null;
        assertNotNull(new FloorHazards(() -> seen).begin());
    }
}
