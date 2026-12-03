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
