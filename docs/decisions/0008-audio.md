# 0008 Sound

## Context
Operators want to hear the room while watching, to talk through the robot and to play prepared sounds. The format and the server rules are in `ctos-api-contract` decision 0009.

## Decision
- The app uses the Android `AudioRecord` and `AudioTrack` directly, 16 kHz mono PCM.
- The microphone follows the video: it opens on `video.start`, closes on `video.stop`, and only records while the app is on screen, so the "REC + MIC" indicator is visible whenever it is open. It is closed while the robot returns to its base.
- Speech and clips go through one queue (`PlaybackQueue`). Speech cuts off a clip, and speech older than half a second is dropped.
- Playback stops when control ends, on `audio.stop`, when the link drops and when parking starts.

## Alternatives rejected
- Buddy SDK speech calls: they do text to speech and speech recognition, there is no call to play or capture raw sound.
- A microphone that stays open with its own console switch: the person at the robot would have a second state to understand. Hearing comes with watching.

## Trade-offs
- BuddyOS also uses the microphone for its wake word. If it keeps the microphone to itself the app records silence; the app logs the loudest sample every 10 seconds so this shows over adb.
- No echo cancellation on the robot. The console silences the room while the operator talks.

## Fix: a refused microphone broke the camera

Symptom: Start camera showed no picture in the console, although the robot logged 30 pictures a second.

Cause: Android refused to start recording (`AudioRecord start() status -38`) without throwing. Each read
then returned zero bytes immediately, so the app sent thousands of empty `audio.frame` messages a
second. The server rejects an empty piece and closes the link. The app did not answer that close, so
it went on sending video and sound into a link the server no longer read.

Fix: the streamer checks that recording started and treats an empty read as a failure, then retries
every two seconds. `sendAudio` never sends an empty piece, and the link client answers a close from
the server so that it reconnects at once. `InteropMain` sends an empty piece against the real server
schema.

Limitation: while Android refuses the microphone there is no sound from the room. The picture is not
affected, and the activity list says the microphone is unavailable.
