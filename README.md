# ctOS-Buddy

Android app for the Bluefrog Buddy robot. It runs as a background service that keeps the robot connected to the ctOS server over the encrypted device link and shows a ctOS screen instead of the face. While someone controls the robot from the web console, the screen names them and lists what happens. While someone watches from the console, it streams the camera and shows a REC dot.

Protocol source of truth: `../ctos-api-contract` (device link, capabilities) and `../ctos-server` (enrollment REST). Robot SDK: the Buddy SDK user guide 2.4 from Bluefrog. It is not part of this repository, keep your copy in `docs/buddy/`.

## Layout

    link/      Plain Java 8: handshake, secure channel, client, enrollment, command handling, motion safety, people list, following, position on the map, routes and SIP phone. Tested on any JDK.
    app/       Android: LinkService, status screen, camera and H.264 encoder, BuddyRobot (the only Buddy SDK user).
    deploy/    BuddyCore application config, Companion domain, link.json example.
    scripts/   deploy.sh (adb), interop.sh (simulated Buddy against the TypeScript server code), render-brand.sh (logos from the web console), phone-test.sh (SIP phone against Asterisk).
    tools/     Fixture generator, reference server and temporary Asterisk used by the tests.
    docs/      Decisions, SDK capability inventory, screenshots, the SDK guide.

## Build and test the link module

Needs a JDK 11 or later and Gradle.

    gradle :link:test

The tests replay a handshake recorded from the TypeScript implementation. After a change in `ctos-api-contract/src/link`, rebuild it (`npm run build` there) and regenerate:

    node tools/make-link-fixture.mjs ../ctos-api-contract
    gradle :link:test
    scripts/interop.sh ../ctos-api-contract

The fixture holds throw-away test keys only.

The SIP phone can also be tried against a real telephone server, started in a container and removed again. Needs Docker.

    gradle :link:testClasses
    scripts/phone-test.sh

## Screens

`docs/screenshots/` has renders of each screen at the Buddy's 1280x800, from the first start to a remote override with its activity log and the REC dot, described in `docs/decisions/0003-screen.md`. The recognition view shows a profile card for a single recognised person (`ctos-api-contract` decision 0018). After a minute with nothing happening the screen stands by, and goes black 5 minutes later (`docs/decisions/0014-standby.md`). They come from `tools/preview/screen.html`, a static copy of `activity_main.xml`, not from a device. Update the page when the layout changes.

## Try the robot logic on a JVM, without a robot

`scripts/interop.sh` starts a reference server made from the TypeScript contract code and connects a simulated Buddy to it. The simulator uses the real client, command handler, and motion watchdog, with a fake robot and synthetic video. The server plays a session: orders (speak, mood, move), an operator taking control, video started and later stopped, a short drive stream and then silence. It passes when:

- every order finishes with `succeeded`,
- the robot receives the drive commands and then stops by itself when the stream ends,
- split video pictures are accepted by the contract parser, join up again and stop after `video.stop`,
- telemetry and the capability report are accepted by the contract parser.

The Android classes (service, screen, Buddy SDK calls) are not part of this and need a device.

## Build the app

1. Install Android Studio (> 4.2) with Android SDK 30 and JDK 11, as in the SDK guide.
2. Put the Maven login Bluefrog gave you in `credentials.gradle` at the repo root (git ignored):

       ext {
           maven_user = "<user>"
           maven_password = "<password>"
       }

3. Set `ANDROID_HOME` or create `local.properties` with `sdk.dir`, then `./gradlew :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/`.

The `app` module is only included when an Android SDK is found, so `link` builds without one.

## Put it on the robot

1. Connect the robot (guide, chapter 2): same network, BuddyCore menu > Connection for the IP. Disable LockTask in the dev menu while developing (chapter 4).
2. `scripts/deploy.sh <robot-ip>`, then reboot the robot.
3. On the robot, type the server address in Host and press Done. It fetches the server key and shows its fingerprint. Compare it with the one on the console's Enrollment page, then press Connect.
4. The robot screen then shows its own fingerprint. In the console, compare it with the pending device and approve. The robot then connects on its own and reconnects after any drop.

After every reboot, turn compressed audio offload off again, or the robot can lose all sound until the next reboot (`docs/decisions/0017-compressed-offload.md`).

To provision the key without trusting the network, write `link.json` from `deploy/link.example.json` (`serverPublicKey` from the server operator) and run `scripts/deploy.sh <robot-ip> link.json`. It takes precedence over the screen.

A server paired on the screen can be dropped while the robot is not online, by holding "Hold to change server".

Use https in production: it is assumed when no scheme is typed. Plain `http://` works in debug builds only, for a test server on the same network.

## What the robot does

| Action | Kind | Effect |
| --- | --- | --- |
| `speak` | order | Says a sentence |
| `set_mood` | order | Sets the BuddyOS mood, visible on the LEDs |
| `move_to` | order | Turns, then drives a distance |
| `drive` | live | Wheel speed |
| `move_head` | order | Turns and tilts the head to an angle |
| `head` | live | Head speed |
| `set_leds`, `leds_off` | order | Shoulder and heart LEDs |
| `set_volume` | order | Speech volume, 0 to 300 % |
| `set_profile_style` | order | Show recognised people as a card or as profiler strips |
| `set_sounds` | order | Announcements and effects, effects only, or silence |
| `return_to_base` | order | Drives to the charging station and parks |
| `set_autopark` | order | Return by itself when idle and low on battery |
| `identify_people` | order | Looks through the camera and names the enrolled people it sees |
| `recognition_view` | direct | Live camera on the robot and in the console with enrolled people named |
| `follow_person` | order | Follows an enrolled person while the operator supervises |
| `follow` | live | Keeps that run going, or ends it |
| `zoom` | live | Zoom of the video, 1x to 4x |
| `hang_up` | live | Declines or ends a phone call |
| `follow_route` | order | Drives the points of a route the server planned on the map of the building |
| `set_pose` | order | Says where the robot stands on the map |
| `set_dock_pose` | order | Where the charging station is on the map, the robot is there while it charges |
| `stop` | live | Stops wheels, head, speech, sounds, following, a route, a phone call and a return to base |

The console can also put a picture or an animated GIF in the window of the override screen, and shows the charging state and network readings (`docs/decisions/0007-screen-pictures-and-status.md`).

Parking uses the BuddyOS docking routine and needs the official station (`docs/decisions/0006-return-to-base.md`). Until the robot is parked the camera is off and only `stop` is accepted. Automatic return is on for new installs, below 20 % battery.

If no `drive` or `head` command arrives for 500 ms, what was moving stops. Telemetry carries the parking state, speech volume, head angles, distance sensors, touched zones, charging state and ambient sound level. The override screen follows the server's `session.controller` message. The camera runs only while a console user watches it, as H.264 at 1280x960 and 30 pictures a second (`docs/decisions/0002-video.md`). The console needs https or localhost to decode it.

While the camera is watched the robot also sends the sound of its microphone, and shows REC + MIC. Operators can talk through the robot and play soundboard clips (`docs/decisions/0008-audio.md`).

The robot plays short tones for buttons and modes, and spoken announcements the server sends when somebody takes control, watches or asks for an enrolment (`docs/decisions/0012-sounds.md`). Its lights are red while somebody is in control and green while it charges.

The console's ctZNOS tab enrols people who press Accept on the robot screen, so that the robot can recognise them (`docs/decisions/0009-recognising-people.md`). A server with the `vision` service recognises for it, much faster, and the robot falls back to itself without it (`docs/decisions/0013-central-recognition.md`). An enrolled person can be followed for up to 3 minutes, while the operator watches or from the Follow button under their name in the recognition view on the robot (`docs/decisions/0011-following.md`). Given a SIP account in the console, the robot registers an extension and answers calls after a warning (`docs/decisions/0010-telephone.md`).

The neck pad and the zoom buttons live in the console (`ctOS`, control page). The other orders get their forms from the capability report. See `docs/decisions/0005-controls.md`, and `docs/sdk-capabilities.md` for what the robot offers beyond this.

## Map and routes

The server owns the digital twin of the building and plans the routes, the robot keeps its position by dead reckoning, takes fixes on its station and from `set_pose`, drives the route in short pieces and reports its position in the telemetry (`pose*`, `route*`). The server opens the autonomous keycard doors on the way and a person helps at lifts. See `docs/decisions/0018-map-navigation.md` and decision 0025 of `ctos-api-contract`. Not tried on a robot yet.

## Not verified yet

The app builds against BuddySDK 2.4.4. On a robot it has been installed and started: the SDK services connect, and the pairing window replaces the face (`docs/screenshots/robot-pairing.png`, a device capture). It has also paired with a server over plain http and reached the idle screen (`docs/screenshots/robot-online.png`, a device capture). With a console user watching, it showed the REC dot (`docs/screenshots/robot-watched.png`, taken with the earlier JPEG video). H.264 video at about 30 pictures a second reaches the console. It reads the head angles and sensors (first values logged at start). The profile screen showed the green charging ring on the station. Commands, driving, head movement, LEDs, volume and zoom have not been verified on it.

Checked against the dex files in `BuddyOS_1.5.0` (BuddyCore, the service APKs and OkBuddyPOC, which embeds an SDK build):

- Import paths of `IUsbCommadRsp`, `ITTSCallback`, `FacialExpression`, `LabialExpression`, `TaskCallback` are correct.
- Signatures used by `BuddyRobot` match: `startSpeaking(String, LabialExpression, ITTSCallback)`, `setMood(FacialExpression, double, callback)`, `enableWheels(int, int, rsp)`, `moveBuddy(float, float, rsp)`, `rotateBuddy(float, float, rsp)`, `emergencyStopMotors(rsp)`, `getGrandAngleFrame()`.
- The `com.bfr.buddy.resource.VISION` permission exists.

Still open:

- Phone calls have not been tried on the robot (decision 0010). Recognition by the server named enrolled people there, but it has not been measured (decisions 0009 and 0013).
- Following has been started on the robot, but how it drives has not been checked. It does not stop for obstacles. Check the list in decision 0011 first, and keep it away from stairs.
- Announcements and sound effects have not been heard on the robot (decision 0012).
- A return to base has reached charging, but none has yet been seen to end in "parked" (decision 0006).
- The direction of the head angles and live head speeds (`docs/decisions/0005-controls.md`). Try small movements first.
- The unit and sign of the angular speed in `USB.setBuddySpeed(linear, angular, acceleration, rsp)` (live drive). SDK 2.4.4 takes an `IUsbCommadRsp` where the guide prints a `TaskCallback`; the app assumes the guide's rad/s. Check with the wheels off the ground first.
