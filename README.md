# ctOS-Buddy

Android app for the Bluefrog Buddy robot. It runs as a background service that keeps the robot connected to the ctOS server over the encrypted device link and shows a ctOS screen instead of the face. While someone controls the robot from the web console, the screen names them and lists what happens. While someone watches from the console, it streams the camera and shows a REC dot.

Protocol source of truth: `../ctos-api-contract` (device link, capabilities) and `../ctos-server` (enrollment REST). Robot SDK: the Buddy SDK user guide 2.4 from Bluefrog. It is not part of this repository, keep your copy in `docs/buddy/`.

## Layout

    link/      Plain Java 8: handshake, secure channel, client, enrollment, drive safety. Tested on any JDK.
    app/       Android: LinkService, status screen, camera streamer, BuddyRobot (the only Buddy SDK user).
    deploy/    BuddyCore application config, Companion domain, link.json example.
    scripts/   deploy.sh (adb), interop.sh (simulated Buddy against the TypeScript server code), render-brand.sh (logos from the web console).
    tools/     Fixture generator and reference server used by the tests.
    docs/      Decisions, contract extensions, the SDK guide.

## Build and test the link module

Needs a JDK 11 or later and Gradle.

    gradle :link:test

The tests replay a handshake recorded from the TypeScript implementation. After a change in `ctos-api-contract/src/link`, rebuild it (`npm run build` there) and regenerate:

    node tools/make-link-fixture.mjs ../ctos-api-contract
    gradle :link:test
    scripts/interop.sh ../ctos-api-contract

The fixture holds throw-away test keys only.

## Screens

`docs/screenshots/` has renders of each screen at the Buddy's 1280x800, from the first start to a remote override with its activity log and the REC dot, described in `docs/decisions/0003-screen.md`. They come from `tools/preview/screen.html`, a static copy of `activity_main.xml`, not from a device. Update the page when the layout changes.

## Try the robot logic on a JVM, without a robot

`scripts/interop.sh` starts a reference server made from the TypeScript contract code and connects a simulated Buddy to it. The simulator uses the real client, command handler, and drive watchdog, with a fake robot and a synthetic camera. The server plays a session: orders (speak, mood, move), an operator taking control, video started and later stopped, a short drive stream and then silence. It passes when:

- every order finishes with `succeeded`,
- the robot receives the drive commands and then stops by itself when the stream ends,
- video frames are accepted by the contract parser and stop after `video.stop`,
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

To provision the key without trusting the network, write `link.json` from `deploy/link.example.json` (`serverPublicKey` from the server operator) and run `scripts/deploy.sh <robot-ip> link.json`. It takes precedence over the screen.

A server paired on the screen can be dropped while the robot is not online, by holding "Hold to change server".

Use https in production: it is assumed when no scheme is typed. Plain `http://` works in debug builds only, for a test server on the same network.

## What the robot does

Capabilities match the Buddy simulator in `ctos-server`: `speak`, `set_mood`, `move_to` (orders) and `drive` (live control). If no drive command arrives for 500 ms the robot stops. The override screen follows the server's `session.controller` message. The camera runs only while a console user watches it (`docs/decisions/0002-video.md`).

## Not verified yet

The app builds against BuddySDK 2.4.4. On a robot it has been installed and started: the SDK services connect, and the pairing window replaces the face (`docs/screenshots/robot-pairing.png`, a device capture). It has also paired with a server over plain http and reached the idle screen (`docs/screenshots/robot-online.png`, a device capture). With a console user watching, it captures camera frames and sends them, and shows the REC dot (`docs/screenshots/robot-watched.png`). Commands and drive have not been verified on it.

Checked against the dex files in `BuddyOS_1.5.0` (BuddyCore, the service APKs and OkBuddyPOC, which embeds an SDK build):

- Import paths of `IUsbCommadRsp`, `ITTSCallback`, `FacialExpression`, `LabialExpression`, `TaskCallback` are correct.
- Signatures used by `BuddyRobot` match: `startSpeaking(String, LabialExpression, ITTSCallback)`, `setMood(FacialExpression, double, callback)`, `enableWheels(int, int, rsp)`, `moveBuddy(float, float, rsp)`, `rotateBuddy(float, float, rsp)`, `emergencyStopMotors(rsp)`, `getGrandAngleFrame()`.
- The `com.bfr.buddy.resource.VISION` permission exists.

Still open:

- The unit and sign of the angular speed in `USB.setBuddySpeed(linear, angular, acceleration, rsp)` (live drive). SDK 2.4.4 takes an `IUsbCommadRsp` where the guide prints a `TaskCallback`; the app assumes the guide's rad/s. Check with the wheels off the ground first.
