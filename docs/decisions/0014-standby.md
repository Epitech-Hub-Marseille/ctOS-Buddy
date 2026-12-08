# 0014 Standby screen

## Context
The screen shows a still picture for days, which can burn into the panel.

## Decision
- After 1 minute with nothing happening: the ctOS logo over a pulsing "Standing-By". After 5 more minutes: black, with the backlight turned down. The times are in `Standby` in the `link` module.
- While standing by, the logo moves every 30 s.
- A touch on the screen wakes it. That touch does nothing else, so it cannot press a button nobody can see.
- Remote control, any command from the console, an announcement, the camera or microphone in use, a call, an enrolment, the recognition view and returning to base also wake it, and it stays awake while they last.
- The app keeps the Android display on. A display switched off by the system would not pass the waking touch to the app.

## Alternatives rejected
- Letting Android switch the display off: the app could not show the standby screen first, and remote control would need a wake lock to bring the screen back.
- Showing BuddyCore's face instead: the screen is opaque on purpose (decision 0003).

## Trade-offs
- The connection window also goes to standby. Someone waiting for an approval has to touch the screen to read the state.
- A touch on the head or body sensors does not wake the screen.
- Not yet tried on the robot: how dark the panel gets, and whether the BuddyCore corner buttons stay visible over the black screen.
