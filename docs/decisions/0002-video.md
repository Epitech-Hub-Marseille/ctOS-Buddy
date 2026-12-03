# 0002 Video and recording indicator

## Context
Operators need to see through the robot's camera. Video is sensitive: people near the robot must know when it is watching. The first version polled `Vision.getGrandAngleFrame()` and sent 480x360 JPEG pictures, capped at 5 a second, which was too slow to drive by. Measured on the robot: a bitmap takes 74 to 83 ms to get and 10 to 14 ms to compress, so that path ends around 11 pictures a second. The camera read directly into the hardware encoder holds 30 a second at 1280x960 and about 2.9 Mbit/s.

## Decision
- The robot announces `video` as H.264, 1280x960, 30 a second (contract decision 0007), streams between `video.start` and `video.stop`, and stops when the link drops.
- For the length of a stream the app asks the Vision service to release the wide angle camera (`Vision.stopCamera(0)`, the use the guide names for it), opens it with Camera2, and gives it back with `Vision.startCamera(0)`.
- The camera writes straight into the encoder surface, 3 Mbit/s, a key picture every 2 seconds and whenever another watcher joins.
- `VideoSender` splits large pictures over messages. When more than 256 KB are waiting to leave it drops pictures until the next key picture, so delay cannot pile up.
- Zoom is a crop on the sensor (`SCALER_CROP_REGION`). The sensor is 4224 pixels wide, so detail is real up to about 3.3x.
- The screen shows a blinking red dot with "REC" from the start of a stream to its stop. While nobody is in control, the idle screen also says the camera is being watched.
- The remote override screen, which names the user, still follows `session.controller` only.

## Alternatives rejected
- Faster JPEG from the SDK bitmap: limited by the time to get the bitmap.
- JPEG from Camera2: reaches the rate, at several times the bandwidth and a third of the pixels.
- WebRTC: needs signalling, STUN and TURN, and a native WebRTC build on Android 9. It also bypasses the signed, encrypted device link that the other ctOS decisions rely on.
- Streaming whenever the link is up: the camera would be on with nobody watching.
- Also requiring someone in control, as the app first did: the console would show nothing to a user who only watches, which is how the contract defines the camera tab.

## Trade-offs
- While someone watches, the Vision service has no wide angle camera, so other BuddyOS features that see (face and motion detection) do not work.
- Opening the camera also evicts the Vision service from the second camera, which it does not take back until a reboot. The SDK cannot read that camera anyway.
- The app needs the Android camera permission. `scripts/deploy.sh` grants it, otherwise a dialog asks on the robot.
- No audio, no recording.
- Watching does not take control, so the robot can show that it is watched but not by whom. Naming watchers needs a new message in the contract. The server logs who started each watch.
- The red dot only proves that this app is capturing. Another app with camera access is outside its control.
