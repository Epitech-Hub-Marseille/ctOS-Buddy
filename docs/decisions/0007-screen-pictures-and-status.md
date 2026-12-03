# 0007 Pictures on the screen, charging and network status

## Context
An operator wants to show a picture to the person at the robot, and both ends should show whether the robot is charging and how it is connected.

## Decision
- The capability report announces `screen.maxImageBytes` (256 KB). The picture arrives as a JPEG in `screen.image` parts (ctos-api-contract, decision 0008).
- The window of the override screen gets a second tab. A new picture is shown at once, the person at the robot switches with the tabs. `ScreenContent` drops it when control ends or passes to somebody else.
- Pictures are checked before they are shown: size, JPEG signature, and at most 2048 pixels a side.
- While charging, the ring and level on the profile screen turn green and the labels say so. The state is read from the robot with the telemetry, every second.
- Telemetry carries `network`, `wifiSignalDbm`, `wifiLinkMbps` and `wifiBandGhz` from Android.

## Alternatives rejected
- A full screen picture: the override screen, with who is in control, must stay visible.
- Keeping the picture after control ends: the screen would show content from nobody.
- The network name in telemetry: Android 9 requires the location permission for it.

## Trade-offs
- The server releases control after 30 quiet seconds, so it holds control while a picture is shown, for 10 minutes at most.
- While the app is paused the screen shows no charging state.
