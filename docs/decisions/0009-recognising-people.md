# 0009 Recognising people

## Context
The robot should recognise people who agreed to it, and follow them on an operator's order (decision 0011). The server rules are in `ctos-api-contract` decision 0010.

## Decision
- The robot recognises with the BuddyOS Vision service. When the server recognises too, it is asked first and the robot is the fallback (decision 0013).
- A face is taken only after the person pressed Accept on the robot screen, below a text that says what is kept. An unanswered question goes away after two minutes. Nothing can be asked while the app is not on screen.
- After Accept the screen shows the camera picture, mirrored, with an outline for the face and a box around the face found. It stays on the robot and is not stored. The screen lists the steps, counts down while the person steps back, and says what is wrong with the picture (nobody, several faces, face cut off). The Vision service refuses to save a face near the border. The result and its reason stay on the screen for 20 seconds or until closed.
- Six pictures are saved under the person's id: from the front, with the head turned a little left and right, chin up, chin down, and from one step further back. The recogniser compares with every saved picture and keeps the closest. The front picture is required within 25 seconds, each other pose is skipped after 10, and fewer than 3 pictures fails the enrolment. The camera cannot tell how far a head is turned, the person is asked and given 3 seconds.
- Enrolling somebody again replaces their earlier pictures once the new ones are saved. A failed attempt removes what it added and keeps the earlier ones.
- The robot keeps a copy of the list the server sends (`people.sync`) and removes every `ppl-` face that is not on it or has expired. It does so offline too, and again later if the camera service was not available. Faces saved by other apps are left alone.
- Forgetting the server on the screen, or being revoked by an admin, empties the list.
- The Vision service keeps a copy of its database from before each change (`/sdcard/identities/identities.bin_bkp`). The app tries to delete it after removing a face. On the robot this does not work, see below.
- `identify_people` looks once and answers with names. The video pauses meanwhile and the REC dot is on whenever the camera is used.
- The recognition view shows the camera on the robot screen, mirrored, with a box on every face and the name and role of enrolled people beside it. Others are marked Unknown. When exactly one enrolled person is in view, a card replaces the label (the profiler style is shown for every enrolled person, smaller for two and smaller again for more, with a small Follow button under the photo): photo, name, title, role, departments and clearances in their console colors (`ctos-api-contract` decision 0018). With the `set_profile_style` order an operator changes between this card and a profiler like the one of Watch Dogs, strips of text over the picture with the same facts. The robot keeps the choice. It is an order because the console already builds its form, so neither server nor console had to change. The photo is the one of the ctZNOS profile, sent with the card to those who consented. Otherwise a red X takes its place. It is kept in the app storage until the next list, or until consent expires. While somebody watches in the console, their video is the same picture, not mirrored, drawn onto the H.264 encoder.
- It starts from the button on the robot or from "Recognise faces" under the camera in the console, and says on the screen who started it. It ends with its Close button or toggle, with Stop all, when an enrolment is asked, when the robot returns to base, after 10 minutes, and, if started from the console, when nobody watches any more. It does not end when the server releases control after 30 seconds of watching.
- A comparison takes a few hundred milliseconds, so pictures are drawn apart from it with the names of the last comparison. Faces are located about as often as the service allows, a named face is compared again every 1.5 seconds and an unnamed one every half second.
- One picture from the service takes about 80 ms (decision 0002), mostly compressing it. Three threads ask in turn so the waits overlap, up to 20 a second, and late pictures are dropped. Measured on the robot screen with nobody watching from the console: 20 a second, with faces located about 4 times a second. A name stays on its face for 3 seconds after the last good score, and a person is named on one face at most.
- The recogniser always names its closest saved face, even for a stranger, so the app only accepts a similarity of 0.40 or more.

## Alternatives rejected
- Recognising on the server from the video: it would only work while someone watches.
- BuddyOS follow me and watch me tasks: they take no target, so they cannot follow a particular person.
- Recognising whenever the camera is on: it would identify people without anyone asking for it. The view is a separate switch.
- Sending the face boxes to the console and drawing them over the normal video: the Vision service and the video cannot both hold the camera.
- Normal video, handing the camera to the Vision service only to recognise: the service only compares faces of its own camera picture, and each handover freezes the video.

## Trade-offs
- Every robot learns faces for itself, a person accepts on each one.
- The face database is the one of BuddyOS. Other apps on the robot with the camera permission can read it.
- More saved pictures also give a stranger more chances to resemble one of them.
- Anyone next to the robot can open the view and read the names of enrolled people in front of it. The consent text says names are shown on the screen. People who accepted an earlier text have to be enrolled again.
- A name held on a box for 3 seconds can be wrong if two people swap places in that time.
- While the view runs the face database is not cleaned. A deleted person loses their name at once and their pictures when the view ends.

## Fix: removed faces were not removed from the file
- Symptom: after deleting a person the app logged `Removing a face failed: Error saving file with identities` with a `NullPointerException`.
- Cause: the string argument of `removeFace` is the path the service saves the database to (read from Vision 2.2.0). The app passed the name of the face.
- Fix: pass `/sdcard/identities/identities.bin`.
- Checked on the robot: after deleting a person the database file was rewritten without them.
- Limitation: the face was removed in memory, so the failure was not retried. A face deleted before this fix may still be in the file until the next successful change, and the clean-up removes it if the service loads it again.

## Open: the backup keeps the last removed face
- Symptom: after a deletion `identities.bin_bkp` still holds the previous database, with the deleted face.
- Cause: the app has the storage permission, but on this robot its process gets the default storage view (`/storage/emulated` mounted with `mask=6`), where it can neither read nor delete files of the Vision service. Why the system does not give it the write view is not known.
- Effect: the deleted face stays in the copy until the next change of the database overwrites it. The service does not load the copy by itself.

## Not verified
Single-picture enrolment succeeded on the robot, matching was unreliable. The recognition view runs there and reads pictures while faces are compared. Not measured: how often enrolment with six pictures succeeds, how well the robot names people from them, the console video drawn onto the encoder, and the 0.40 limit. The app logs the closest saved face and score during the view (`LiveRecognition`) to tune it.
