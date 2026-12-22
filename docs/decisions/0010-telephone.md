# 0010 Telephone

## Context
The robot should have an extension on the company PBX and be callable. The operator chose that it answers by itself after a warning.

## Decision
- A small SIP user agent in the `link` module: registration over UDP with digest authentication, incoming calls only, G.711 (PCMU or PCMA) over RTP. Its socket is connected to the configured server, so nothing else can reach it.
- The account comes from the ctOS server on each connection and stays in memory. It is dropped when the link drops, so a revoked robot stops answering.
- The robot rings aloud with a banner, answers after the configured delay, plays two beeps and only then lets the caller be heard. Hang up (Decline while ringing) is on the screen and in the console, and `stop` hangs up too.
- Calls are only taken while the app is on screen and not returning to its base. A running call ends if that changes.
- During a call the video microphone gives way to the call microphone (Android 9 records for one user at a time), and speech and sound clips of the operator are ignored.

Update (decision 0020): the robot can now place calls from its screen. The "no outgoing calls" line below was the reason then, not now.

## Alternatives rejected
- A SIP library: the Android SIP API is deprecated and absent on some builds, and PJSIP means native binaries to build and ship for a feature that needs a few message types.
- Answering only when someone at the robot presses a button: the operator wanted to reach an unattended room.
- Placing calls from the robot: not asked for, and it would allow the console to make the robot dial out.

## Trade-offs
- Anyone who can dial the extension can listen into the room after the warning. Restrict who may call it on the PBX.
- No TLS or SRTP: signalling and sound cross the network readable between the robot and the PBX.
- No NAT traversal beyond what the PBX does. Robot and PBX should share a network.
- Echo cancellation is only requested from Android, the caller may hear themselves.

## Tests
`SipPhoneTest` and `TelephoneTest` run against a fake server. `scripts/phone-test.sh` runs the phone against Asterisk in a temporary container (`tools/asterisk`). It has not been tried on the robot against a real PBX.
