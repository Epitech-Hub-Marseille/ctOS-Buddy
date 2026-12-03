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
