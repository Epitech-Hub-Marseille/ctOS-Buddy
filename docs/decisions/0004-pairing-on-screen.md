# 0004 Pairing from the robot screen

## Context
Installing a robot needed a file with the server key pushed over adb. It should be enough to type the server address on the robot.

## Decision
- Without a configuration, the Host field is editable. Entering an address fetches `GET /api/v1/server-key`.
- The key is not pinned yet: the screen shows its fingerprint, computed on the robot, and a Connect button.
- Once accepted it is stored in the private files of the app and never replaced by a later fetch. Changing server needs a long press, and is refused while the robot is online.
- https is assumed. Redirects are not followed. `link.json` still wins when present.

## Alternatives rejected
- Connecting as soon as the key arrives: whoever answers at that address, or sits between, would be trusted for good and could drive the robot and use its camera.
- Typing the key or its fingerprint on the robot: too long to type.

## Trade-offs
- The protection rests on the installer really comparing the fingerprints.
- Someone with physical access can point an offline robot that was paired on screen at another server. Use `link.json` where that matters.
