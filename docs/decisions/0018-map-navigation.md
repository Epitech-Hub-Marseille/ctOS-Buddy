# 0018 Position on the map and driving routes

The shared decision, with the server's side, is 0025 in `ctos-api-contract`. This is what the robot does.

## Context
The server plans a route over the map of the building and sends the robot places. The robot has no lidar and no SLAM, and nothing in this repository has read its wheel encoders or IMU yet.

## Decision
- `link/.../nav` holds the position and the driving, plain Java like following.
- `PoseEstimator` keeps level, x, y, heading and a confidence by dead reckoning. It is told what the robot did, not what the wheels measured: a finished `move_to` (turn first, then straight), a live `drive` for as long as commands come (counted for 600 ms at most after the last one, the dead-man timer stops the wheels after 500 ms), and a failed move adds doubt. Confidence loses 1 % a metre and 2 % a radian.
- Fixes: `set_pose` from an operator or an AI (confidence 1), and charging, because the robot only charges on its station, whose position the server sends with `set_dock_pose` when the robot connects and whenever the map changes. The position is in the telemetry (`pose*`).
- `follow_route` takes a level and points written `x,y;x,y` in metres of that level. `RouteFollower` refuses when the position is unknown or below 0.3, when the level differs, with more than 40 points or a piece longer than 20 m, while returning to base or following somebody, and when the floor sensors cannot be read. It turns to the next point and drives in pieces of at most 4 m, answers the order at once and reports `route` (driving, arrived, failed, stopped), `routeId` and `routeNote` in the telemetry.
- It ends on `stop`, on `drive`, `move_to`, `return_to_base` and `follow_person`, when the floor under the robot changes (`FloorHazards`, the baseline and tolerance of following, decision 0011), when a piece fails, when a piece takes longer than 20 s plus 10 s a metre, when the app leaves the screen and when the link drops. Nobody is left to open doors or help at a lift then.
- `NavigationCommands` wraps the other handlers, so `move_to` and `drive` keep the position told about everything that moves the robot.

## Alternatives rejected
- Driving from the server leg by leg: a dropped link would leave the robot mid-route and orders time out after 30 s.
- Using the wheel encoders now: they are documented (840 steps a turn) but their sign, wrap and slip have not been read on this robot.

## Trade-offs
- The commanded move is taken for the move made. A wheel that slips, a bump or a push is not seen, so the position drifts and the confidence only falls.
- No obstacle or person detection beyond the floor sensors. Like following, it is for use with somebody watching.
- Turning left is positive, as in `move_to`. If `moveBuddy` or `rotateBuddy` turn the other way on this robot (see decision 0005 and the README), every route turns the wrong way. Check it first.

## Not verified
Nothing here has run on a robot, only against fakes (`NavigationTest`, `FloorHazardsTest`). To check, with a hand on the robot and the wheels off the ground first: that a `move_to` of 1 m forward and 90 degrees left leaves the pose where the robot is, that a route to a point two metres away ends there, how far the position drifts over 20 m, and what the floor sensors read at the edge of the route.
