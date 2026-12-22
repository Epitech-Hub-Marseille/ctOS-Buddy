# 0019 AI agents are shown as a pin, not announced

Status: in use.

## Context
AI agents such as Monika run the site with an API key. Announcing each of their takeovers aloud, with the buzz, the engage sound and the red override screen, was too loud for something that happens all day. Separately, the server took control as "ctOS map" every time a Buddy connected, because the position of the charging station was sent like an operator command.

## Decision
- The server marks a controller as an agent when it acts with an API key (`isAgent` in `session.controller` and in the device summary).
- The Buddy keeps its idle screen, plays no engage sound and leaves its status light alone for an agent. A blinking orange pin with "AI" shows that one is in control. A picture an agent sends still opens the override screen, since it is meant to be seen.
- The server announces nothing aloud for an agent taking control or watching. When an agent opens a camera every device that can play sound gets a short sound, at most once every 3 seconds per device. There are two, cut from recordings of the robot: a 5.1 kHz tone and a 10.5 kHz blip, in either order (`blip-tone`, `tone-blip`, setting `CAMERA_SOUND`). The buzz stays for what is critical: failures, announcements of lockdown or security alerts, and a person taking control.
- The console shows the same blinking orange pin in place of the "controlled by" text.
- The position of the station is sent without taking control, so the map never appears as a controller.

## Rejected
- Muting agents by role: they hold the same operator role as people.
- A flag on the key: every key is an agent today, there is nobody else to tell apart.

## Trade-offs
- The link carries 16 kHz sound, so the blip loses what lies above 8 kHz and sounds duller than the recording.
- Anyone near the robot gets less warning that an agent moves it. The pin and the beep for cameras are what remains, failures are still spoken.
- A person using an API key (a script) is treated as an agent.
