# 0001 Architecture of the Buddy app

## Context
The robot must stay connected to the ctOS server like a background service, show a status screen instead of the face, and reuse the device link defined in ctos-api-contract. The Buddy SDK (guide 2.4) is only usable between onSDKReady and onPause of a BuddyActivity, and BuddyCore draws the face behind every app.

## Decision
- Two Gradle modules. `link` is plain Java 8 with no Android classes: handshake, encrypted channel, message codec, enrollment, reconnect and the drive safety rules. `app` is the Android part: service, screen and the one class that calls the Buddy SDK (`BuddyRobot`).
- `LinkService` is a foreground service that owns enrollment, the link, telemetry and the camera. The activity only displays the state held in `LinkStatusStore`.
- The activity registers the robot in `RobotHost` from onSDKReady and removes it in onPause. While no robot is registered, order commands fail with "Robot is not ready" and drive commands are ignored.
- The app starts with BuddyCore (`Autostart: true` in the application config) so the service and the activity come up after a reboot without anyone touching the robot.
- The face is hidden by an opaque window (`CtosTheme` overrides the transparent BuddyTheme) and by not calling setViewAsFace. BuddyCore's menu and close buttons are set to ON_TOUCH so they do not clutter the status screen but stay reachable for a technician.
- The robot identity is an ECDSA P-256 key generated in the Android Keystore, so the private key is never readable. The pinned server key is pushed with adb in `link.json`, or fetched from the address typed on the screen (decision 0004).
- The wire code is a port of the TypeScript client, checked by a fixture recorded from it (`tools/make-link-fixture.mjs`) and by a live run against the TypeScript server code (`scripts/interop.sh`).

## Alternatives rejected
- One Android module: the crypto and protocol code could not be tested without a device or an emulator, and could not be compared with the TypeScript implementation.
- Running the link inside the activity: Companion pauses the app for other tasks (speech, touch reactions), the connection would drop each time.
- Calling the SDK from the service: the guide only promises the SDK between onSDKReady and onPause. If a later SDK version allows it, only `RobotHost` and the activity change.
- Pre-shared token or mutual TLS for the robot: rejected in ctos-api-contract decision 0002, same reasons apply.

## Trade-offs
- Robot actions need the app in the foreground. If Companion or a technician moves another app on top, commands fail until the app is back. The link, telemetry (tablet battery as fallback) and enrollment keep working.
- Uninstalling the app deletes the Keystore key, the robot must be enrolled again and the old device removed in the console.
- The SDK import paths of the AIDL types are not printed in the guide, they are listed in `BuddyRobot` and must be confirmed on the first build.

## Fix: robot stayed not ready after a pause
- Symptom: video stayed black and commands were refused while the app was in front. The screen read "Not ready, commands are refused".
- Cause: the robot was released in `onPause` and only handed back in `onSDKReady`. SDK 2.4.4 repeats that call from `onStart`, so a pause followed directly by a resume never got the robot back. BuddyOS did exactly that when it relaunched the app.
- Fix: `RobotAttachment` hands the robot back on resume once the SDK has been ready. `RobotAttachmentTest` covers the sequence.
- Safeguard: attach, detach and the reason video is waiting are logged.
