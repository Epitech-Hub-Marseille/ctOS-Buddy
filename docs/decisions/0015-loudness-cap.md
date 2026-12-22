# 0015 Loudness cap

Status: in use again.

## Context
The audio of the Buddy locks up, and only a reboot brings it back. It did so on a critical announcement sent at 200 %, with compressed offload still on (decision 0017), so loudness is a suspected cause and not a proven one.

Levels of that announcement: peak 0.0 dBFS, average -9.8 dBFS, loudest 20 ms -4.2 to -3.1 dBFS. At 100 %, which plays safely: peak -1.2, average -15.4, loudest 20 ms -9.3 to -7.9.

## Decision
- Everything the app plays goes through `LoudnessCap` in the `link` module: no peak over -1.4 dBFS, no 20 ms over -5.6 dBFS, no second over -11.2 dBFS. Each is 15 % of amplitude under what locked up.
- The server keeps critical announcements between 80 % and 170 %, 170 % being the default.
- The cap is in the app so that it covers every source: announcements, soundboard clips, operator speech, the telephone and effects.

## Alternatives rejected
- Capping on the server: it would miss sound the app makes itself, and each new source would have to remember it.
- Capping the peak only: announcements that play safely already peak near full scale.

## Trade-offs
- Loud music sounds quieter, and the gain can step audibly between windows.
- The media volume is not covered. Announcements are still played at the full media volume.
- The voice of BuddyCore (`speak`) does not go through the app's audio and is not capped.
