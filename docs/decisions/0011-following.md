# 0011 Following a person

## Context
An operator should be able to have the robot follow a particular enrolled person. The operator chose that it only does so while supervised: it ends if the operator disconnects, the person is lost, an obstacle or low battery appears, or after a few minutes. The robot drives on its own here, so the 500 ms dead-man rule of live drive (decision 0005) is not enough by itself.

## Decision
- The order `follow_person` starts a run and answers with the reason when it cannot. It carries a session chosen by the console. The console then sends the direct action `follow` with `keep` and that session twice a second. Without it for 2 seconds the run ends. A late message never starts an ended run again.
- The console stops sending when its page is hidden or left. Following also ends when the controller changes or is released, nobody watches the camera, the link drops, the operator drives, moves or turns the head, sends `stop`, the robot returns to base, the recognition view ends, or the app leaves the screen. Tilting the head stays allowed.
- On the robot a touch on the top of the head or the button of the view stops it. At the start the server has it announce whom it follows and how to stop it (decision 0012). Without the voice service only the screen says so.
- It starts only for a person enrolled on this robot, with the camera watched, not charging, with at least 25 percent battery and readable sensors. It ends after 3 minutes.
- The recognition view (decision 0009) is the eye: following switches it on, and the followed box is drawn dashed on the robot screen and in the video.
- Identity comes from the face. The robot moves only after two matches in separate comparisons. In between it follows the body from `detectPerson`, for 60 seconds at most after the last match. A body continues the previous one when their heights differ by a factor of 1.35 at most and it overlaps it or moved less than 0.8 of its width; bodies of other heights are ignored. It is given up when two bodies could continue it, it shows another enrolled face, or it is gone for more than 4 seconds.
- Without the person it stands still. It ends after 15 seconds without a first recognition, or 8 seconds without them later.
- It turns to face the person and drives forward to about 1.2 m, at most 0.3 m/s and 1.4 rad/s, the limit of the wheels. Past 10 degrees off centre it turns harder. With the person more than 12 degrees off centre it stops driving and turns on the spot, at least 0.8 rad/s, until they are within 6 degrees. It never drives backwards. Distance and direction are estimated from the size and place of the face or body. A picture older than one second is not driven on.
- It does not stop or slow for obstacles, see below. It keeps its distance from the person by their size in the picture only.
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
- The distances assume an average adult and a field of view that was not measured. A body seen from the side looks further away, and nothing else keeps the robot off it.
- Without obstacle stops the robot drives into whatever is between it and the person, at up to 0.3 m/s. Whoever supervises has to stop it.
- If the app process dies, nothing in the app can stop the wheels. Live drive has the same limit.

## Fix: pressing Follow did nothing
- Symptom: three orders to follow in a row, no movement and no message in the console. The camera had not been started, the recognition view had been opened on the robot.
- Cause: the robot refused, as it should without a watcher. The console ended its run on the refusal and with it lost the order the reason was read from.
- Fix: the console keeps the reason on its own and shows it. Follow starts the camera and sends the order once the page shows a picture, or says after 8 seconds that there is none. The app logs a refusal.
- Limitation: the console part is tested as plain functions, not as a rendered panel.

## Obstacle stops removed
- Symptom: following was refused or ended within seconds with "Something is too close in front", at 11 cm and at 2 cm, with the way clear. The front left ultrasound of the robot read 111 mm in readings hours apart while the other front sensors read nothing. Which sensor read 2 cm is not known.
- Tried first: disregarding the 111 mm reading. Following still ended.
- Decision: the operator chose to remove every stop based on the distance sensors, and to keep the floor sensors.
- To bring them back: first log each front sensor on the robot while following and find which readings are false.

## Fix: the person was lost when seen from behind
- Symptom: following broke off soon after the person turned their back.
- Cause: the body was trusted for 15 seconds only, forgotten after 1.5 seconds without a detection, after a single missed detection while the face was visible, after a step too large for the boxes to overlap, or when anybody crossed it.
- Fix: the limits above.
- Limitation: the longer and looser hold makes it likelier to take somebody else of the same size, for instance one who steps to where the person just vanished. The robot then follows them until a face is compared or 60 seconds pass. Not tried on the robot.

## Turning near the edge of the picture
- Symptom: the robot turned too slowly for a person near the edge, who then left the picture.
- Fix: more turn speed past 15 degrees and the cap raised from 0.6 to 1.0 rad/s, the cap of live drive. The turn made while a picture is looked at is now taken off the angle seen in it; before, it was counted only from the moment the result arrived, which at higher speed would overshoot.
- Limitation: the turn is worked out from the speeds ordered, the wheels are not read. Not tried on the robot.

## Fix: turning was still too slow
- Symptom: after the change above the robot still lagged behind a person moving sideways.
- Cause: besides the gentle speeds, the robot's log showed looks of 0.25 to 0.5 s that often missed the person, and every miss stopped the turn. The acceleration of live drive was used as well.
- Fix: more turn speed from 5 degrees off centre, a cap of 1.4 rad/s for following only (live drive stays at 1.0), 1.2 instead of 0.5 m/s² while following, and a turn towards the last sighting goes on for up to a second through missed looks.
- Limitation: a fast turn with no obstacle stop. The effect of the acceleration on turning was not measured. Not tried on the robot.

## Fix: it drove forward while it still had to turn
- Symptom: the robot went on forward, in a wide arc, towards a person well to its side.
- Cause: it drove up to 25 degrees off centre while turning.
- Fix: turning on the spot, as described under Decision. Two limits (12 and 6 degrees) keep it from flipping between turning and driving.
- Limitation: it stops and starts more for a person who weaves, and falls further behind during a turn. Not tried on the robot.

## Following started on the robot
- In the recognition view on the robot screen every recognised face has a Follow button under its name, while nobody is followed. Pictures sent to the console have no buttons.
- Such a run has no console supervision: no heartbeat is expected, and losing the console, its control or the link does not end it. The people next to the robot supervise.
- It ends like any run otherwise (person lost, floor change, head touch, battery, time limit), with Stop following on the screen, when the recognition view ends, and when an operator drives, turns the head or presses Stop.
- A refusal is shown on the robot screen for a few seconds.
- Rejected: asking the console to supervise a run it did not start, which would make the button useless with nobody at the console.
- Trade-off: anyone who can touch the screen can start the robot moving, without an operator and without obstacle stops.

## Not verified
Following has been started on the robot. How it drives has not been checked; the logic is tested against a fake robot. To check there, with a hand on the robot: that the floor sensors report values and what they read at an edge, the direction of turning, the head tilt of 20 degrees at the start, how long one look takes (logged as `follow look took`), and the distance estimates. Do not use it near stairs before the floor sensors have been checked.
