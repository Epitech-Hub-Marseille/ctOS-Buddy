# 0012 Announcements, robot sounds and lights

## Context
People near the robot should hear when it is taken over: remote control, remote watching, an enrolment request, overrides of other systems. Buttons and modes should have sounds. It must not become annoying. The BuddyOS voices were not wanted.

## Decision
- The server writes the sentences and has them synthesised, the robot only plays them (`ctos-api-contract` decision 0011). The robot reports `audio.announcements` and receives `audio.announce` parts.
- The button and mode sounds are plain tones made in `Effect`, so there are no sound files to ship.
- Both go through one player in the app, `RobotSounds`, separate from operator speech and soundboard clips. It holds up to four sounds and plays them one after another.
- Button clicks always play. Other effects are held back when the same occasion happened recently, and each new request extends the quiet time.
- The order `set_sounds` chooses `all`, `effects` or `off`. The choice is stored on the robot.
- Announcements are played at the full Android media volume, which is put back afterwards. Effects stay at the usual volume.
- The lights show red while somebody is in control, otherwise green while charging, otherwise the neutral mood (`StatusLight`). They are set when that state changes, so a light or mood ordered by the operator stays until then.
- Nothing is played while a phone call has the speaker. `stop` silences what is playing.
- Following no longer speaks through the BuddyOS voice, the announcement of the server replaces it.

Update (decision 0020): six more effects for the keypad, calls, the wake-up button and the map. They are tones as well.

## Alternatives rejected
- `BuddySDK.Speech` for the announcements: the voice was not wanted.
- Synthesis on the robot: a second speech engine to install and keep up to date on every robot.
- Recorded effect files: more to license and ship for six short tones.

## Trade-offs
- Without the voice service nothing is announced. A followed person then only has the screen to tell them how to stop.
- An operator who talks through or listens to the robot also hears its announcements in the room sound.
- The `speak` order still uses the BuddyOS voice.

## Not verified
The loudness of announcements and effects is not tuned. The lights have not been checked on the robot, and BuddyOS may set its own over them, for example on the charging station.
