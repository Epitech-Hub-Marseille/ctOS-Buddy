# 0021 Louder calls and voice traces

## Context
On the first calls from the robot the other side was faint and so was the microphone. The robot sits a metre or more from the person, and telephone sound (G.711, 8 kHz) arrives at a low level. The loudness cap (decision 0015) exists because the audio of the Buddy locked up on loud sound, so the fix could not be a louder speaker setting alone.

## Decision
- `VoiceGain` raises each direction towards a steady loudness (about -18 dBFS): at most 6 times for the caller and 10 times for the microphone. It follows the voice quickly downwards and slowly upwards, leaves silence and hiss (under about -50 dBFS) alone, and never lets a peak pass 30000 of 32768.
- The speaker still goes through `LoudnessCap`, which stays the last word on what the audio of the Buddy is given.
- A call plays at the full media volume (`CallVolume`), put back when the line closes, as announcements already do.
- The call page shows two traces while on the line, copied from the AI view of the console: loudness as a zig-zag line over about four seconds, the person at the robot in yellow above, the other side in cyan below. `LevelTrace` keeps the points, and the view drives its clock, so silence draws flat.
- The traces show the loudness after the gain, which is what is heard and what is sent.

## Trade-offs
- A louder microphone also lifts the echo of the speaker into the line. Android's echo cancellation (`VOICE_COMMUNICATION`) is the only protection, so the other side may hear themselves more. Lower `MAX_GAIN_SENT` in `Telephone` if so.
- If the app is killed in a call, the media volume stays at maximum until someone sets it again.
- Fixed numbers, not tuned on the robot.

## Tests
`VoiceGainTest`, `LevelTraceTest`, and a `TelephoneTest` that sends faint sound both ways and reads the levels.
