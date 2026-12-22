# 0023: Designed sounds, keys in a call, and the emergency screens

Date: 2026-12-22. Status: accepted.

## Sounds
`Synth` makes sound from filtered noise, pitch sweeps, frequency modulation, thuds and echoes, from a fixed seed. `Designs` holds
the sounds (page open, menu, scan, data burst, unlock, lock, refused, sub drop, power up, warning) and `Alarms` the emergency
alarms. They follow the dry, mostly textural interface sound of modern thrillers and near-future films: no melody, no rising chime
arpeggios. They are our own synthesis, not samples of any library. `Effect` keeps the old plain tones for the existing buttons.
`SoundsTest` still holds every effect to under half a second, silent at both ends. `LoudnessCap` applies to all of it.

## Keys in a call
`Dtmf` and `RtpStream.sendDigit`. When the other side offers `telephone-event` (RFC 4733) in its answer, keys go as events,
three end packets each. Otherwise they go as two-tone sound in the voice. The call page shows the keys sent on a line under the
number. The call volume is its own slider, on top of the volume of the robot.

## Emergencies
`emergency.state` makes the robot cover its screen with the message, stop its wheels and head, and play the alarm
(`EmergencyAlarm`): 30 seconds for the AI network shutdown, a faint bed without end for the lockdown. See contract decision 0028.
