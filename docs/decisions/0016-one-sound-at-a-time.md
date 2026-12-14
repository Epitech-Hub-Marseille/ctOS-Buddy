# 0016 One sound at a time

Status: in use. It does not cover the audio daemon, see decision 0017 for what stopped the lockups in testing.

## Context
The audio of the Buddy locks up, and only a reboot brings it back. In one captured lockup a second stream started (48 kHz) while the BuddyOS audio daemon was playing an MP3 (44.1 kHz), and the main output stayed blocked in a write. Two sounds at once is the suspected cause, not a proven one.

## Decision
- The speaker (operator voice, clips, telephone) and the robot sounds (announcements, effects) take turns through `SpeakerTurn`.
- The speaker releases its track after half a second without sound. It used to keep one open for good.
- The built-in voice (`speak`) takes the same turn through `SpeechQueue`, one sentence at a time, and keeps it until the SDK reports the end, plus half a second for its stream to close. After 60 s without an answer the turn is given up.

## Trade-offs
- Operator speech waits for a running announcement, and what piles up beyond half a second is dropped.
- A long clip holds back announcements and effects until it ends.
- Sounds of BuddyOS itself, such as those of its audio daemon, can still play at the same time as ours.
- At most 8 sentences wait; further `speak` orders fail.
