# 0011 Following a person

## Context
An operator should be able to have the robot follow a particular enrolled person. The operator chose that it only does so while supervised: it ends if the operator disconnects, the person is lost, an obstacle or low battery appears, or after a few minutes. The robot drives on its own here, so the 500 ms dead-man rule of live drive (decision 0005) is not enough by itself.

## Decision
- The order `follow_person` starts a run and answers with the reason when it cannot. It carries a session chosen by the console. The console then sends the direct action `follow` with `keep` and that session twice a second. Without it for 2 seconds the run ends. A late message never starts an ended run again.
- The console stops sending when its page is hidden or left. Following also ends when the controller changes or is released, nobody watches the camera, the link drops, the operator drives, moves or turns the head, sends `stop`, the robot returns to base, the recognition view ends, or the app leaves the screen. Tilting the head stays allowed.
- On the robot a touch on the top of the head or the button of the view stops it. At the start the server has it announce whom it follows and how to stop it (decision 0012). Without the voice service only the screen says so.
- It starts only for a person enrolled on this robot, with the camera watched, not charging, with at least 25 percent battery and readable sensors. It ends after 3 minutes.
- The recognition view (decision 0009) is the eye: following switches it on, and the followed box is drawn dashed on the robot screen and in the video.
- Identity comes from the face. The robot moves only after two matches in separate comparisons. In between it follows the body from `detectPerson`, for 15 seconds at most after the last match, and gives it up when another body overlaps it, it shows another enrolled face, or it is gone for more than 1.5 seconds.
- Without the person it stands still. It ends after 15 seconds without a first recognition, or 8 seconds without them later.
- It turns to face the person and drives forward to about 1.2 m, at most 0.3 m/s and 0.6 rad/s. It never drives backwards. Distance and direction are estimated from the size and place of the face or body. A picture older than one second is not driven on.
- Something closer than 70 cm ahead stops forward motion, closer than 35 cm ends the run. Something within 70 cm for 5 seconds while the person is estimated further than 1.8 m ends it too.
- The seven floor sensors are read when the run starts. A change of more than 30, or 25 percent if larger, of any that read something ends it. Without a usable floor reading it does not start. Their positions and units are not documented, so no fixed limit is used. Their values are in the telemetry (`floorSensors`).
- The wheels are driven from a 100 ms tick that also feeds the dead-man timer, so they stop if the tick stops.

## Alternatives rejected
- The BuddyOS "follow me" task: it takes no target, and its stop rules are not ours.
- `startVisualTracking` of the Vision service: it locks on any person it finds, so the app could not say which one.
- Face only: the robot would lose anybody who walks away from it.
- Following without supervision until stopped: not wanted by the operator.
- Searching by turning around when the person is lost: more unattended movement for little gain.

## Trade-offs
- The match limit of 0.40 is not tuned (decision 0009). A false match could make the robot follow a stranger.
- A body carries no identity. Two people changing places while only one body is detected goes unnoticed until a face is compared.
- The distances assume an average adult and a field of view that was not measured. A body seen from the side looks further away, the distance sensors are what keep the robot off it.
- The sensors only look at their own height and directions. Table tops, thin legs and glass can be missed.
- If the app process dies, nothing in the app can stop the wheels. Live drive has the same limit.

## Not verified
Nothing of this has run on the robot. The logic is tested against a fake robot. To check there, with a hand on the robot: that the floor sensors report values and what they read at an edge, the direction of turning, the head tilt of 20 degrees at the start, how long one look takes (logged as `follow look took`), and the distance estimates. Do not use it near stairs before the floor sensors have been checked.
