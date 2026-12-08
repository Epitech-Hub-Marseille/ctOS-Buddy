# 0013 Recognition by the server, the robot as fallback

## Context
Recognition with the Vision service of the robot failed often: a face and its signature take about 0.4 seconds, a name came about every 1.5 seconds, and following lost its target. The server rules are in `ctos-api-contract` decision 0012.

## Decision
- When the server says it recognises, every look of the recognition view, of following and of `identify_people` sends the wide camera picture (1024x768, JPEG quality 75) and uses the faces in the answer.
- Without an answer within 0.8 seconds the robot looks with its own Vision service, as in decision 0009. After 3 pictures in a row without an answer it leaves the server alone for 10 seconds. The log says each time the recogniser changes.
- Bodies for following are still detected on the robot.
- Enrolment is unchanged on the robot, which keeps its own signatures for the fallback. When the server recognises, the consent text also says that it keeps signatures and receives camera pictures, and only then the app sends it a whole picture for each of the saved ones, after the face was saved and before it answers.
- Which text was shown is decided when the question arrives. A person who read the other text sends nothing, whatever the connection does meanwhile.
- The limit of 0.40 for a match is the same number on both sides but belongs to different models.

## Alternatives rejected
- A better model on the robot: BuddyOS offers no way to replace its own, and a second one in the app would be as slow on this processor.
- Server only: the robot could neither recognise nor follow without the network.
- Cutting the faces out on the robot before sending: locating them is the slow vision service again.

## Trade-offs
- Whoever stands in front of the camera while the robot looks is in the pictures sent, enrolled or not. The server does not keep them.
- People enrolled before have to be enrolled again on each robot. Until then the server cannot name them, and while it answers the robot does not ask its own recogniser about them.
- Two stores of signatures, which can disagree about the same person.

## Not verified
The path is covered by tests and `scripts/interop.sh`. On the robot, two people were enrolled again and the server named them with scores of about 0.5 to 0.9. Not measured: the time of a look over Wi-Fi, how well the server names people in pictures of this camera, and following with it.

## Recognising in the video
- Context: the recognition view handed the camera to the Vision service, so the console got redrawn pictures at 20 a second or less instead of the 30 a second video.
- The camera now stays with the app. A still is captured beside the video about twice a second, sent as JPEG (1280x960, quality 60, about 100 KB) and recognised by the server. The video is not marked: the console draws the boxes from `people.seen`, which carries them for pictures flagged `fromVideo`.
- The robot screen shows the camera on a TextureView under the marks.
- This replaces the fallback for the view and for `identify_people`: without an answer the view says that ctOS is not answering and names nobody. `identify_people` still looks on the robot when the server does not recognise at all.
- Following still hands the camera to the Vision service, because only it finds bodies. The video drops to the redrawn pictures for the length of a run.
- Rejected: keeping the fallback in the view, which means switching cameras and losing the video whenever the server is slow.
- Trade-offs: a mark lags its face by up to a second on a moving person. The pictures share the link with the video.
- Not verified: whether the camera of the robot accepts the three outputs, how the screen preview is oriented, and the rate while recognising.

### The console draws the same card

The video panel of the console draws the faces the server found with the card of the robot (`FaceBoxes`,
rules in `lib/profilerCard.ts`): the photo or a red X, the name as "Surname, First", title, role,
departments and clearances in their colors. Somebody the reader may not know (`restricted`) gets a red
lock over television static instead of the photo, and red strips reading "Restricted, Restricted" and
RESTRICTED. A face no profile answers to gets the static without a lock, "Profile not registered in
ctZNOS" as the name, smaller to stay on one line, and "FACIAL RECOGNITION FAILED" as the title.

The robot screen draws the same two cards (`ProfilerPainter.drawBlocked`). Restricted there means a known
person who did not allow their card to be shown, so their name is no longer written on the robot screen
either. These cards are drawn whatever style (card or profiler) the robot is set to.
