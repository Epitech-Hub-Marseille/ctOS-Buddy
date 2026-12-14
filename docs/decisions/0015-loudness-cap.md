# 0015 Loudness cap

Status: switched off. Loudness was not the cause (decision 0017). `LoudnessCap` and its tests stay, the app does not call it.

## Context
The audio of the Buddy locks up, and only a reboot brings it back. Loud sound is the suspected cause, not a proven one.

## Decision
- Everything the app plays goes through `LoudnessCap` in the `link` module: no 20 ms window averages over -10 dBFS or peaks over -2 dBFS.
- The limits sit just under what ctOS announcements reach, which play safely.
- The cap is in the app so that it covers every source: announcements, soundboard clips, operator speech, the telephone and effects.

## Alternatives rejected
- Capping on the server: it would miss sound the app makes itself, and each new source would have to remember it.
- Capping the peak only: announcements that play safely already peak near full scale.

## Trade-offs
- Loud music sounds quieter, and the gain can step audibly between windows.
- The media volume is not covered. Announcements are still played at the full media volume.
- The voice of BuddyCore (`speak`) does not go through the app's audio and is not capped.
