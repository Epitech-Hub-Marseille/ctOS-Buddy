# 0002 Video and recording indicator

## Context
Operators need to see through the robot's camera. Video is sensitive: people near the robot must know when it is watching. The contract (decision 0004 in `ctos-api-contract`) defines video, and the SDK gives a 1024x768 bitmap from `Vision.getGrandAngleFrame()`.

## Decision
- The robot follows the contract: it announces `video` (JPEG, 480x360, at most 5 per second) in the capability report, sends `video.frame {data}` between `video.start {fps}` and `video.stop`, and stops when the link drops.
- Each frame is scaled to 480x360 and compressed, lowering the quality until the base64 text is at most 48,000 characters. A frame that still does not fit is skipped.
- Frames are dropped, never queued, when more than two frames are already waiting in the socket.
- The screen shows a blinking red dot with "REC" while the capture thread runs, driven by the same flag that starts and stops capture. While nobody is in control, the idle screen also says the camera is being watched.
- The remote override screen, which names the user, still follows `session.controller` only.

## Alternatives rejected
- WebRTC: needs signalling, STUN and TURN, and a native WebRTC build on Android 9. It also bypasses the signed, encrypted device link that the other ctOS decisions rely on.
- H.264 or MJPEG over a second connection: a second channel to authenticate and firewall for little gain at this resolution.
- Streaming whenever the link is up: the camera would be on with nobody watching.
- Also requiring someone in control, as the app first did: the console would show nothing to a user who only watches, which is how the contract defines the camera tab.

## Trade-offs
- JPEG over base64 costs about 33 percent extra bandwidth and gives low frame rates and quality. Fine for driving a robot, not for reading text.
- Watching does not take control, so the robot can show that it is watched but not by whom. Naming watchers needs a new message in the contract. The server logs who started each watch.
- The red dot only proves that this app is capturing. Another app with camera access is outside its control.
