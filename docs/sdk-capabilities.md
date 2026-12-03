# What the Buddy can do, and what ctOS uses of it

Sources: the classes in BuddySDK 2.4.4, the user guide 2.4, and one robot read over adb (December 2026). "In ctOS" means reachable from the web console. Nothing that moves the robot has been tried on hardware yet.

## The robot

| Item | Value |
| --- | --- |
| Board | Qualcomm SDM660, 8 cores, about 2.8 GB RAM, 19 GB data partition |
| System | Android 9 (API 28), userdebug build with test keys, `eng.buddy.20221207.155735` |
| BuddyOS services | BuddyCore 1.5.0, USB 1.7.1, Vision 2.2.0, Speech 2.7.0, Companion 1.13.1 |
| Screen | 800x1280 at 320 dpi, used in landscape (640x400 dp) |
| Cameras | Two, active array 4224x3136, focal length 3.57 mm (id 0) and 3.16 mm (id 1), both held by the Vision service |
| Radios | Wi-Fi in use. Bluetooth and NFC are present as Android features and switched off. The app switches Bluetooth on to dock |
| Android sensors | The Android sensor service lists none. Robot sensors only come through the SDK |

## Motors

| SDK (`BuddySDK.USB`) | Limits in the guide | In ctOS |
| --- | --- | --- |
| `enableWheels` | | Done before the first wheel movement |
| `moveBuddy(speed, distance)`, `rotateBuddy(speed, angle)` | 0.05 to 0.7 m/s | `move_to`, at 0.3 m/s and 60 deg/s |
| `setBuddySpeed(linear, angular, acceleration)` | 0.56 m/s, 1.4 rad/s | `drive`, capped at 0.5 m/s and 1.0 rad/s |
| `emergencyStopMotors` | | `stop`, and the dead-man timer |
| `setWheelSpeed`, `moveBuddy` with a curve, acceleration or braking zone | | Not used |
| `rotateNoPrecision`, `goStraightNoPrecision` | | Not used |
| `enableNoMove`, `enableYesMove` | | Done before the first head movement |
| `buddySayNo(speed, angle)` | 140 deg/s, 90 degrees each side | `move_head` yaw, at 50 deg/s |
| `buddySayYes(speed, angle)` | 49.2 deg/s, -35 to 45 degrees | `move_head` pitch, at 30 deg/s |
| `buddySayNoStraight`, `buddySayYesStraight`, `buddyStop*Move` | | `head`, capped at 60 and 30 deg/s |

Readable through `BuddySDK.Actuators`: head angles (in telemetry), head and wheel motor status, wheel speeds, the last ten wheel encoder steps (840 per turn). `USB.registerCb` pushes motor and sensor data as it arrives. Only the head angles are used.

## Lights

Three LEDs: right shoulder (0), left shoulder (1), heart (2).

| SDK | In ctOS |
| --- | --- |
| `updateAllLed`, `updateLedColor` | `set_leds`, effect solid |
| `blinkAllLed`, `blinkLed` (period up to 5000 ms) | `set_leds`, effect blink |
| `fadeAllLed` | `set_leds`, effect fade, all LEDs only |
| `stopAllLed` | `leds_off` |
| `updateAllLedWithPattern`, `stop*Led` for one LED | Not used |

## Sensors

| Sensor | SDK (`BuddySDK.Sensors`) | In ctOS |
| --- | --- | --- |
| 4 time-of-flight, front (3) and back, up to 1300 mm, 0 means nothing in range | `TofSensors()`, distance and error | Telemetry, in mm |
| 2 ultrasound, front, up to 800 mm | `USSensors()`, distance and amplitude | Telemetry, distance only |
| Touch: torso, both shoulders, head top, left and right | `BodyTouchSensors()`, `HeadTouchSensors()`, touched and proximity | Telemetry, touched zones |
| Microphone array | `Microphone()`: ambient level, direction of a sound, "OK Buddy" score | Telemetry, ambient level only |
| Battery | `Battery()`: level, charging | Telemetry |
| 7 cliff sensors | `CliffSensors()` | Not used |
| 2 inertial units, head and body | `HeadIMU()`, `BodyIMU()` | Not used |

The proximity sensors report nothing until `USB.enableSensorModule(true)`, which the app calls at start. The two side time-of-flight sensors cross over: `FrontRight()` looks to the robot's left. Telemetry names say where a sensor looks.

Telemetry is a sample at a fixed interval. A short touch between two samples is not seen.

## Camera and vision

| SDK (`BuddySDK.Vision`) | In ctOS |
| --- | --- |
| `getGrandAngleFrame` (1024x768 bitmap, wide camera) | Not used, about 11 a second at best. Video reads the camera directly, see decision 0002 |
| No zoom call exists | `zoom`, a crop on the sensor, 1x to 4x |
| `startCamera`, `stopCamera` | Borrow the wide camera while someone watches |
| `getStatus` | Not used |
| Face and person detection, tracking, motion detection, colour detection | Not used |
| Face enrolment and recognition (`saveFace`, `recognizeFace`, ...) | Not used |
| QR codes and ArUco markers, with pose estimation | Not used |
| `getCVResultFrame` (picture with the detections drawn) | Not used |

The second camera (id 1) is the "zoom camera". The guide marks it "NOT SUPPORTED YET" and the SDK returns no frame from it. Through Android's camera API the wide camera offers sizes up to 4160x3120 and a digital zoom of up to 8x.

## Speech and sound

| SDK (`BuddySDK.Speech`) | In ctOS |
| --- | --- |
| `loadReadSpeaker`, `startSpeaking`, `stopSpeaking` | `speak`, `stop` |
| `setSpeakerVolume`, `getSpeakerVolume` (0 to 300) | `set_volume`, and telemetry |
| Pitch, speed, voice | Not used |
| Speech to text: Cerence tasks, Google STT, VoCon grammars, GSpeech | Not used |

The app does not open the microphone and sends no audio.

## Face, screen and behaviours

| SDK | In ctOS |
| --- | --- |
| `UI.setMood` (face and LEDs) | `set_mood`. The ctOS screen covers the face, so the LEDs are what shows |
| Facial expressions, face events, gaze (`lookAt`), listen animation, face touch listeners | Not used, the face is covered |
| PIN lock, notifications, menu and close buttons, quit dialog | Not used from the console |
| `Companion` task `startDocking` (not in the guide) | `return_to_base` and automatic return, see decision 0006 |
| `Companion`: `raiseEvent`, tasks such as follow me, watch me, random stroll, realign, tell the day or the hour, BI tasks | Not used |
| `Network.getState` | Not used |
| `readOrCreateConfig`, `isDevMode` | Not used |

## Candidates for later

Roughly in order of usefulness for remote operation:

1. Cliff sensors in telemetry, and a refusal to drive towards a drop. Needs the position of each of the seven sensors, measured on the robot.
2. Obstacle stop for live drive, using the distance sensors.
3. QR or ArUco reading as an order that returns what the robot sees.
4. Microphone audio to the console. Needs an audio message in ctos-api-contract and, on BuddyOS 1.5, bypassing the wake word.
5. Follow me and random stroll. These drive the robot on their own, outside the 500 ms dead-man rule, so they need their own stop behaviour first.

Face recognition is possible in the SDK. It processes biometric data and should not be added without a decision on consent and retention.
