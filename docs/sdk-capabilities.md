# What the Buddy can do, and what ctOS uses of it

Sources: the classes in BuddySDK 2.4.4, the user guide 2.4, and one robot read over adb (December 2026). "In ctOS" means reachable from the web console. How the robot moves on these calls has not been checked systematically.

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
| 2 ultrasound, front, up to 800 mm | `USSensors()`, distance and amplitude | Telemetry, distance only. The left one of the robot read reports 111 mm with nothing there. Following does not use these or the front light sensors, decision 0011 |
| Touch: torso, both shoulders, head top, left and right | `BodyTouchSensors()`, `HeadTouchSensors()`, touched and proximity | Telemetry, touched zones |
| Microphone array | `Microphone()`: ambient level, direction of a sound, "OK Buddy" score | Telemetry, ambient level only |
| Battery | `Battery()`: level, charging | Telemetry |
| 7 cliff sensors, positions and units not documented | `CliffSensors()`, distance, alarm, error | Telemetry, and following ends when one changes |
| 2 inertial units, head and body | `HeadIMU()`, `BodyIMU()` | Not used |

The proximity sensors report nothing until `USB.enableSensorModule(true)`, which the app calls at start. The two side time-of-flight sensors cross over: `FrontRight()` looks to the robot's left. Telemetry names say where a sensor looks.

Telemetry is a sample at a fixed interval. A short touch between two samples is not seen.

## Camera and vision

| SDK (`BuddySDK.Vision`) | In ctOS |
| --- | --- |
| `getGrandAngleFrame` (1024x768 bitmap, wide camera) | Enrolment and the recognition view. About 11 a second at best, so normal video reads the camera directly, see decision 0002 |
| No zoom call exists | `zoom`, a crop on the sensor, 1x to 4x |
| `startCamera`, `stopCamera` | Borrow the wide camera while someone watches |
| `getStatus` | Not used |
| `detectFace` | Enrolment, and `identify_people` and the recognition view when the server does not recognise |
| `detectPerson` | Following, decision 0011 |
| Visual tracking, motion detection, colour detection | Not used |
| `saveFace`, `recognizeFace`, `removeFace`, `getSavedNames` | Consenting people only, decisions 0009 and 0013 |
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

The app records and plays sound through the Android audio classes, not the SDK (decision 0008). The SDK has no call for raw sound. The SIP phone (decision 0010) does not use the SDK either. Announcements arrive as sound from the server and the effects are tones made by the app (decision 0012).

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

1. A refusal to drive live towards a drop. Needs the position of each of the seven floor sensors, measured on the robot.
2. Obstacle stop for live drive, using the distance sensors.
3. QR or ArUco reading as an order that returns what the robot sees.
4. Random stroll. It drives the robot on its own, so it needs its own stop behaviour first.
