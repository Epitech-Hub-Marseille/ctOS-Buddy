package com.ctos.buddy.link.nav;

import com.ctos.buddy.link.follow.FloorGuard;
import com.ctos.buddy.link.follow.FloorReading;
import com.ctos.buddy.link.follow.Surroundings;
import java.util.function.Supplier;

/**
 * Ends a route when the floor under the robot is no longer the floor it started on, the rule following uses
 * (decision 0011). Where each of the seven floor sensors sits is not documented, so what they read when the route
 * starts is taken for the floor. A robot that cannot read them does not start.
 */
public final class FloorHazards implements RouteFollower.Hazards {
    private final Supplier<Surroundings> sensors;
    private FloorGuard guard;

    public FloorHazards(Supplier<Surroundings> sensors) {
        this.sensors = sensors;
    }

    @Override
    public synchronized String begin() {
        FloorReading[] floor = floorNow();
        guard = FloorGuard.startingOn(floor);
        return guard == null ? "The robot cannot read the floor sensors, so it does not drive on its own" : null;
    }

    @Override
    public synchronized String stopReason() {
        if (guard == null) {
            return "The floor sensors were not read at the start";
        }
        return guard.isStillFloor(floorNow()) ? null : "The floor changed under the robot, a drop or an obstacle";
    }

    private FloorReading[] floorNow() {
        Surroundings now = sensors.get();
        return now == null ? null : now.floor();
    }
}
