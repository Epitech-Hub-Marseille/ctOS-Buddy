# 0020 Side rail, outgoing calls, wake-up button and map

The shared parts (`map.plan`, `ai.request`, `ai.requested`) are in `ctos-api-contract`, decision 0026. This is what the robot does.

## Context
The idle screen was one page. The operator asked for a side menu like the tool dock of the console's control page, and three things on it: telephone calls to PBX numbers, a button to ask an AI to come, and the campus map. Decision 0010 said the robot never places calls, and 0012 said effects are plain tones.

## Decision
- The profile screen has a rail on the left (`@id/rail`) with Status, Details, Call, Map, AI and People. The first five are pages of the idle screen, People opens the live camera and never stays selected. The rail is hidden during remote override, which has to stay the only thing to read. The selected page is state of the screen, not of the link.
- **Calls out.** `SipPhone.dial` sends an INVITE offering PCMU and PCMA, answers one digest challenge (401 or 407), follows Record-Route, ACKs and ends with BYE, or CANCEL while it rings (the 487 is ACKed). A number may only hold `0-9 + * #`, 32 at most, and `#` is written `%23` in the address. A call that rings for 45 s is given up. The robot only dials while registered, with no other call, and not while it is returning to its base. Nobody else can make it dial: the order comes from the touch screen only, there is no link command for it.
- While dialling the robot plays a ringback, and when the other side answers a short tone, not the two warning beeps of an incoming call: whoever placed the call knows the line is open. The microphone indicator, the call banner and the hold on the video microphone work as for an incoming call. The banner is left out on the call page itself, which shows the number, the state and the hang-up button.
- **Wake-up button.** One `ai.request` frame to the server and the answer `ai.requested` on the screen. The server rate-limits it to one every 30 s per robot.
- **Map.** Drawn from outlines (`MapPlan`) with the position the robot already keeps (`PoseEstimator`): an arrow for the heading and a halo as wide as the doubt. The level follows the robot until a level tab is touched. Read only: nothing on this screen sends the robot anywhere.
- **Sounds.** New effects: `KEY` (always played, like `CLICK`), `DIAL`, `CALL_CONNECTED`, `CALL_ENDED`, `AI_CALL`, `MAP_OPEN`. Effects stay muted while a call has the speaker, so the tone of the answer is played by the telephone itself.

## Alternatives rejected
- Plan pictures on the robot: 2000 px PNGs are megabytes per level. Outlines are 17 kB for the whole building.
- Tapping a room to send the robot there: the robot drives without lidar (0018). Asked for later, it needs its own decision.
- A list of numbers from the server: the operator chose a free dial pad. See the trade-off.

## Trade-offs
- Anybody who can touch the screen can call any number the PBX lets this extension call. Restrict what the extension may dial on the PBX (a 403 is shown as "The PBX does not let this extension call that number").
- Calls out are not encrypted either (0010): no TLS or SRTP.
- The map is sent when the robot connects. A map saved on the server later reaches it at the next connection.
- A robot built with this change connected to a server without `ai.request` is closed by it (an unknown frame is a protocol error): update the server first.

## Not verified
Dialling has run against a fake PBX (`SipPhoneTest`, `TelephoneTest`), not against a real one. The screen, the map and the sounds have not been looked at on the robot.
