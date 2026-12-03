# 0005 Remote controls

## Context
The console could speak, set a mood, move and drive. The robot also has a two-axis neck, three LEDs, a speaker volume, a camera and a set of sensors. What the SDK offers is listed in `docs/sdk-capabilities.md`.

## Decision
- Anything that has a beginning and an end is an order (`move_head`, `set_leds`, `leds_off`, `set_volume`). The console builds their forms from the capability report, so they need no console code.
- Anything held or immediate is a direct action (`head`, `zoom`, `stop`) with its own widget on the device page. The server checks them against the same report, so the contract and the server did not change.
- Live head control follows the rule of live drive: the console resends every 100 ms and the robot stops the axis after 500 ms of silence, or when the controller leaves. Wheels and head each have their own `DriveSafety` timer, so holding one does not keep the other alive.
- The SDK cancels a running movement when it receives a new one, so the app only calls the head speed functions when the speed changes.
- `stop` halts wheels, head and speech.
- Zoom is a centred crop of the camera sensor (decision 0002). It goes back to 1x when the camera stops.
- Sensor values travel as extra telemetry metrics, which the console already displays.

## Alternatives rejected
- Head as orders only: nudging the camera around by filling a form is unusable while watching video.
- Using the zoom camera: the guide marks it unsupported.
- Face expressions and gaze as actions: the ctOS screen covers the face, an operator would see no effect.

## Trade-offs
- Zoom adds no detail beyond about 3.3x, where the crop gets narrower than the video.
- Zoom counts as a command for the server, so using it takes control and the robot shows the override screen.
- Speeds for `move_head` and `head` are fixed or capped well under the motor limits.

## Fix: head commands did nothing
- Symptom: `move_head` and the neck pad had no effect and the app logged no error.
- Cause: the manifest lacked `com.bfr.buddy.resource.HEAD`. The USB service threw inside its own process (`Permission com.bfr.buddy.resource.HEAD is required while companion is running`) and never called the response callback.
- Fix: declare the permission. `ManifestPermissionsTest` lists the resources the app uses; add to it with every new kind of SDK call.
- Limitation: a call rejected this way still gives the app no answer, so an order waiting on it never completes. Look in the whole logcat, not only the app's lines, when something silently does nothing.

## Fix: wheels could keep turning when the app left the screen
- Symptom: none seen, found while adding following.
- Cause: once the activity pauses, the robot is released, and the dead-man timer then has nothing to call.
- Fix: the wheels are stopped just before the release, if live drive or following was moving them.
- Limitation: a killed process gets no chance to do this. Not tried on the robot.

## Not verified
The direction of the target angles in `buddySayNo` and `buddySayYes` (the app sends a positive speed and a signed angle), the direction of the live head speeds, and the motor behaviour after `emergencyStopMotors`. Check on the robot with room around the head.
