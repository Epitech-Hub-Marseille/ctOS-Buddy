# 0022: Volume slider and preferences behind a maintenance code

Date: 2026-12-22. Status: accepted.

## Context
The person at the robot needs a volume, and a technician needs a few settings (sound mode, standby
delay, call audio, detaching from the server) that a passer-by must not change.

## Decision
- **Volume** sits on the Status page and is open to everybody. It scales the PCM of `Speaker` and
  `RobotSounds` before `LoudnessCap` (decision 0015), which still has the last word. Gain is
  `(percent / 70)²`: the default of 70 % equals the loudness before this change, 100 % is about twice the
  amplitude. The system volume is left alone (`CallVolume` still raises it in a call).
- **Preferences** are kept by `AppPreferences` (SharedPreferences `ctos_preferences`): volume, standby
  minutes (1, 2, 5, 10) and call gain (OFF, NORMAL, HIGH, which set the maximum of `VoiceGain`).
- **The SETUP page** starts locked behind an 8 digit maintenance code. An operator or admin reads theirs on
  the profile page of the console and can renew it. The robot sends `maintenance.verify`, and the server
  answers `maintenance.checked` (contract decision 0027). The robot never keeps or logs the code.
- It stays open until closed, until another page is chosen, or 2 minutes without a touch. The unlocked state
  lives only in `PreferencesPanel`, so a restart of the app locks it again.
- Detaching from the server needs a 2 second press.

## Consequences
Without a connection to a server nothing can be unlocked. That is deliberate: no code is stored on the robot.
