# 0006 Return to base

## Context
Somebody had to put the robot back on its charging station by hand. BuddyOS 1.5.0 contains a docking routine in the Companion service (task `startDocking`, not listed in the user guide): it finds the official station over Bluetooth, looks for its marker, watches for obstacles, backs on guided by infrared and charges. Read from the Companion APK, it then waits for the battery to fill and drives off the station again.

## Decision
- The app starts that routine with `Companion.createTask` and does no driving of its own.
- Once the battery has been charging for 5 seconds the routine is stopped, so the robot stays on the station. If charging ends within the next 10 seconds the return counts as failed.
- `return_to_base` starts it and succeeds at once, since docking outlasts the server's order timeout. Telemetry reports `parking` as away, returning, parked or failed with the reason.
- Automatic return: battery at or below the threshold (20 % unless changed), not charging, nobody controlling or watching, for 30 seconds. `set_autopark` changes it from the console and the robot stores the choice.
- Until the robot is parked the camera stays off and every command is refused except `stop`. Driving input or speech cannot interfere with the routine, and `stop` remains the way to halt a robot that moves on its own.
- A return ends on `stop`, after 4 minutes, or when the routine reports an error. After a cancel or a failure the robot waits 10 minutes before returning by itself again, and after 3 failures in a row it stops trying until it charges, the setting changes or somebody presses the button.
- The app switches Bluetooth on beforehand, otherwise the routine asks somebody to do it.
- Video pauses during a return, the routine needs the camera, and resumes afterwards. The robot's idle screen says that it is moving on its own.

## Alternatives rejected
- A docking routine of our own: it would have to reproduce the station's Bluetooth and infrared protocol.
- Leaving the routine running after docking: the robot leaves the station once full.
- Waiting for the order until parked: the server fails orders after 30 seconds.

## Trade-offs
- This depends on an undocumented task of this BuddyOS version.
- The 500 ms dead-man rule does not apply. The robot keeps returning if the link drops, bounded by the 4 minute limit and the routine's own timeouts.
- The cancel button needs the link.

## Fix: the app froze once the robot was charging
- Symptom: after docking, the console stayed on "returning", video stayed paused and commands and telemetry stopped. Only force stopping the app helped.
- Cause: a deadlock. `AutoPark` stops the routine while holding its lock. `Task.stop()` does not return until the app has taken the routine's "cancelled" answer, which arrives on another thread and waited for the same lock. Thread stacks read from the running app showed both sides.
- Fix: answers from the routine are handed to a separate thread, so BuddyOS gets its call back at once. `AutoParkTest` reproduces the sequence with a stop that waits for its answer.
- Limitation: if `Task.stop()` hung for another reason, parking, commands and telemetry would wait with it.

## Not verified
A return has reached charging on the robot, and it read charging again minutes later after the app was restarted. Not yet seen: a return running through to "parked" in the app, and the robot staying on the station over a long period. Automatic return is on for new installs. Watch one manual return end in "parked" before relying on it.
