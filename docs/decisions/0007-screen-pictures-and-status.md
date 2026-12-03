# 0007 Pictures on the screen, charging and network status

## Context
An operator wants to show a picture to the person at the robot, and both ends should show whether the robot is charging and how it is connected.

## Decision
- The capability report announces `screen.maxImageBytes` (256 KB). The picture arrives as a JPEG in `screen.image` parts (ctos-api-contract, decision 0008).
- The window of the override screen gets a second tab. A new picture is shown at once, the person at the robot switches with the tabs. `ScreenContent` drops it when control ends or passes to somebody else.
- Pictures are checked before they are shown: size, JPEG or GIF signature, and at most 2048 pixels a side.
- The report also announces `screen.maxAnimationBytes` (2 MB), so animated GIFs are accepted. `ImageDecoder` of Android 9 decodes both and plays the animation as often as the file says, without another library.
- While charging, the ring and level on the profile screen turn green and the labels say so. The state is read from the robot with the telemetry, every second.
- Telemetry carries `network`, `wifiSignalDbm`, `wifiLinkMbps` and `wifiBandGhz` from Android.

## Fix: the app crashed on an animated GIF
- Symptom: showing a GIF ended the app within a second, with `Fatal signal 6` on `AnimatedImageTh` and the abort message `Failed to get JNIEnv for JavaVM`.
- Cause: `ImageDecoder.createSource(ByteBuffer)` over a byte array makes Android 9 read the data through Java (`ByteArrayStream::read`). Later frames are read on the animation thread, which is not attached to the Java machine.
- Fix: write the picture to a temporary file in the cache, decode from the file and delete it. The decoder then reads natively.
- Checked on the robot with a throwaway app and a four frame GIF: from memory it aborted as above, from a file it kept running and survived being released.
- Limitation: no automated test, the fault only exists on the device. A direct byte buffer was not tried.

## Alternatives rejected
- A full screen picture: the override screen, with who is in control, must stay visible.
- Keeping the picture after control ends: the screen would show content from nobody.
- The network name in telemetry: Android 9 requires the location permission for it.

## Trade-offs
- The server releases control after 30 quiet seconds, so it holds control while a picture is shown, for 10 minutes at most.
- While the app is paused the screen shows no charging state.
