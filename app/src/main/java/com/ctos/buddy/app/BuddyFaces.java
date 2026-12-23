package com.ctos.buddy.app;

import com.ctos.buddy.R;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Environment;
import android.os.SystemClock;
import android.util.Log;
import com.bfr.buddy.vision.shared.Detections;
import com.bfr.buddy.vision.shared.FaceRecognition;
import com.bfr.buddy.vision.shared.IVisionRsp;
import com.bfr.buddysdk.BuddySDK;
import com.ctos.buddy.link.people.CentralFaces;
import com.ctos.buddy.link.people.EnrolmentProgress;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceCamera;
import com.ctos.buddy.link.people.FaceDatabase;
import com.ctos.buddy.link.people.FaceException;
import com.ctos.buddy.link.people.FaceFraming;
import com.ctos.buddy.link.people.FaceObservation;
import com.ctos.buddy.link.people.LearnedFace;
import com.ctos.buddy.link.people.PhotoCrop;
import com.ctos.buddy.link.people.PictureTaking;
import com.ctos.buddy.link.people.Sighting;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Face recognition of the Buddy Vision service (SDK 2.4.4). Behaviour read from Vision 2.2.0:
 * recognizeFace always names its closest face, removeFace counts positions in getSavedNames and
 * saves on a thread of its own, and every write keeps a copy of the previous database.
 * saveFace adds a picture each time, also under a name already saved.
 * Only use it while the activity is on screen, like BuddyRobot.
 */
final class BuddyFaces implements FaceDatabase {
    private static final String TAG = "BuddyFaces";
    private static final int WIDE_ANGLE_CAMERA = 0;
    /** Lowest confidence of a detected body. The SDK default of 0.8 misses people who are partly in view. */
    private static final float PERSON_THRESHOLD = 0.6f;
    private static final long ANSWER_TIMEOUT_MS = 5_000;
    private static final int LOOK_ATTEMPTS = 10;
    private static final long LOOK_PAUSE_MS = 400;
    private static final int PREVIEW_WIDTH = 512;
    private static final int PREVIEW_HEIGHT = 384;
    /** Size of the wide camera picture of the vision service, see docs/sdk-capabilities.md. */
    private static final int PICTURE_WIDTH = 1024;
    private static final int PICTURE_HEIGHT = 768;
    private static final int PHOTO_SIDE = 240;
    private static final int PHOTO_QUALITY = 80;
    /** These pictures share the link with the video, which is dropped when the link falls behind. */
    private static final int SENT_QUALITY = 60;
    /** The database BuddyOS keeps, and the copy it writes before every change. */
    private static final String DATABASE = "identities/identities.bin";
    private static final String DATABASE_BACKUP = "identities/identities.bin_bkp";

    private final CentralFaces central;
    private final Consumer<FacePreview> viewfinder;
    private Boolean wasServerLast;

    /** For reading and removing saved faces only, nothing is sent anywhere. */
    BuddyFaces() {
        this(null);
    }

    /** @param central recognition by the server, null to recognise on the robot only */
    BuddyFaces(CentralFaces central) {
        this(central, preview -> {
        });
    }

    /** @param viewfinder shows the camera picture while a face is being taken, and null afterwards */
    BuddyFaces(CentralFaces central, Consumer<FacePreview> viewfinder) {
        this.central = central;
        this.viewfinder = viewfinder;
    }

    @Override
    public List<String> labels() throws FaceException {
        try {
            String[] names = BuddySDK.Vision.getSavedNames();
            return names == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(names));
        } catch (RuntimeException error) {
            throw new FaceException("The face database cannot be read: " + error.getMessage());
        }
    }

    /**
     * The string removeFace takes is the file the service writes the database to afterwards, although
     * it reads like the name of the face. Passing the name made every removal fail to be written, so
     * a removed face came back when the vision service restarted.
     */
    @Override
    public void forget(int index, String label) throws FaceException {
        String database = new File(Environment.getExternalStorageDirectory(), DATABASE).getAbsolutePath();
        awaitAnswer("Removing a face", answer -> BuddySDK.Vision.removeFace(index, database, answer));
        deleteBackup();
    }

    @Override
    public LearnedFace learn(String label, Guide guide) throws FaceException {
        try {
            guide.show(EnrolmentProgress.Step.CAMERA, "Starting my camera", 0);
            startCamera();
            return new PictureTaking(new EnrolmentCamera(), guide).take(label);
        } finally {
            viewfinder.accept(null);
        }
    }

    /**
     * Every face in front of the camera now, from the server when it answers and from the robot
     * otherwise. The camera must be started.
     *
     * @param isToCompare which faces the robot compares with the saved ones, the others are only
     *     located. The server compares every face.
     */
    List<FaceObservation> observe(Predicate<FaceBox> isToCompare) throws FaceException {
        List<FaceObservation> fromServer = observeOnServer();
        noteRecogniser(fromServer != null);
        return fromServer != null ? fromServer : observeOnRobot(isToCompare);
    }

    private List<FaceObservation> observeOnServer() throws FaceException {
        if (central == null || !central.isAvailable()) {
            return null;
        }
        byte[] picture = wholeJpeg();
        return picture != null ? central.look(picture) : null;
    }

    private void noteRecogniser(boolean isServer) {
        if (wasServerLast == null || wasServerLast != isServer) {
            Log.i(TAG, isServer ? "recognising on the server" : "recognising on the robot");
            wasServerLast = isServer;
        }
    }

    /** Null when the camera gives no picture. */
    private static byte[] wholeJpeg() {
        Bitmap picture = BuddySDK.Vision.getGrandAngleFrame();
        if (picture == null) {
            return null;
        }
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        picture.compress(Bitmap.CompressFormat.JPEG, SENT_QUALITY, jpeg);
        return jpeg.toByteArray();
    }

    private List<FaceObservation> observeOnRobot(Predicate<FaceBox> isToCompare) throws FaceException {
        Detections faces = detect();
        List<FaceObservation> seen = new ArrayList<>();
        try {
            for (int index = 0; index < faces.getNumOfDetections(); index++) {
                FaceBox box = boxOf(faces, index);
                seen.add(new FaceObservation(box, isToCompare.test(box) ? compare(faces, index) : null));
            }
        } catch (RuntimeException error) {
            throw new FaceException("Recognition failed: " + error.getMessage());
        }
        return seen;
    }

    /** Every person's body in front of the camera now, also from behind. The camera must be started. */
    List<FaceBox> bodies() throws FaceException {
        try {
            Detections people = BuddySDK.Vision.detectPerson(PERSON_THRESHOLD);
            List<FaceBox> boxes = new ArrayList<>();
            for (int index = 0; people != null && index < people.getNumOfDetections(); index++) {
                boxes.add(boxOf(people, index));
            }
            return boxes;
        } catch (RuntimeException error) {
            throw new FaceException("Person detection failed: " + error.getMessage());
        }
    }

    private static Sighting compare(Detections faces, int index) {
        FaceRecognition closest = BuddySDK.Vision.recognizeFace(faces, index);
        return new Sighting(withoutDate(closest.getName()), closest.getScore());
    }

    private static FaceFraming framingOf(Detections faces) {
        float[] first = faces.getNumOfDetections() == 1 ? position(faces, 0) : null;
        return FaceFraming.of(faces.getNumOfDetections(), first, PICTURE_WIDTH, PICTURE_HEIGHT);
    }

    private static FaceBox boxOf(Detections faces, int index) {
        double[] pixels = PhotoCrop.inPixels(position(faces, index), PICTURE_WIDTH, PICTURE_HEIGHT);
        return new FaceBox((float) pixels[0] / PICTURE_WIDTH, (float) pixels[1] / PICTURE_HEIGHT,
                (float) pixels[2] / PICTURE_WIDTH, (float) pixels[3] / PICTURE_HEIGHT);
    }

    /** A missing picture only leaves the previous one on the screen, the enrolment goes on. */
    private void showPreview(Detections faces, FaceFraming framing) {
        Bitmap picture = BuddySDK.Vision.getGrandAngleFrame();
        if (picture == null) {
            return;
        }
        RectF box = null;
        if (faces.getNumOfDetections() == 1) {
            FaceBox found = boxOf(faces, 0);
            box = new RectF(found.left, found.top, found.right, found.bottom);
        }
        Bitmap small = Bitmap.createScaledBitmap(picture, PREVIEW_WIDTH, PREVIEW_HEIGHT, true);
        viewfinder.accept(new FacePreview(small, box, framing == FaceFraming.GOOD));
    }

    @Override
    public List<Sighting> look() throws FaceException {
        startCamera();
        List<FaceObservation> seen = observe(box -> true);
        for (int attempt = 1; attempt < LOOK_ATTEMPTS && seen.isEmpty(); attempt++) {
            pause(LOOK_PAUSE_MS);
            seen = observe(box -> true);
        }
        List<Sighting> sightings = new ArrayList<>();
        for (FaceObservation face : seen) {
            sightings.add(face.sighting);
        }
        return sightings;
    }

    /** Saved names carry the day they were saved, as in "ppl-0123456789ab@261203101500". */
    private static String withoutDate(String name) {
        if (name == null) {
            return "";
        }
        int mark = name.indexOf('@');
        return mark < 0 ? name : name.substring(0, mark);
    }

    void startCamera() throws FaceException {
        awaitAnswer("Starting the camera", answer -> BuddySDK.Vision.startCamera(WIDE_ANGLE_CAMERA, answer));
    }

    /** Left, top, right and bottom of one face. */
    private static float[] position(Detections faces, int index) {
        return new float[] {faces.getLeftPos()[index], faces.getTopPos()[index],
                faces.getRightPos()[index], faces.getBottomPos()[index]};
    }

    /** One look. The first pictures after a camera start are often empty, so callers look repeatedly. */
    private static Detections detect() throws FaceException {
        try {
            Detections faces = BuddySDK.Vision.detectFace();
            if (faces == null) {
                throw new FaceException("The vision service gave no answer");
            }
            return faces;
        } catch (RuntimeException error) {
            throw new FaceException("Face detection failed: " + error.getMessage());
        }
    }

    static void pause(long milliseconds) throws FaceException {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
            throw new FaceException("Interrupted");
        }
    }

    private static byte[] photograph(Detections faces) throws FaceException {
        Bitmap picture = BuddySDK.Vision.getGrandAngleFrame();
        if (picture == null) {
            throw new FaceException("The camera gave no picture");
        }
        PhotoCrop crop = PhotoCrop.around(position(faces, 0), picture.getWidth(), picture.getHeight());
        if (crop == null) {
            throw new FaceException("The position of the face could not be read");
        }
        Bitmap cut = Bitmap.createBitmap(picture, crop.left, crop.top, crop.width, crop.height);
        double scale = Math.min(1.0, (double) PHOTO_SIDE / Math.max(crop.width, crop.height));
        Bitmap small = Bitmap.createScaledBitmap(cut, Math.max(1, (int) (crop.width * scale)),
                Math.max(1, (int) (crop.height * scale)), true);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, PHOTO_QUALITY, jpeg);
        return jpeg.toByteArray();
    }

    /** A removed face must not live on in the copy the vision service made before removing it. */
    private static void deleteBackup() {
        File backup = new File(Environment.getExternalStorageDirectory(), DATABASE_BACKUP);
        if (backup.exists() && !backup.delete()) {
            Log.w(TAG, "the backup of the face database could not be deleted, is storage access granted?");
            LinkStatusStore.get().addEvent(Words.of(R.string.event_facedb_copy));
        }
    }

    private final class EnrolmentCamera implements FaceCamera {
        private Detections seen;

        @Override
        public FaceFraming look() throws FaceException {
            seen = detect();
            FaceFraming framing = framingOf(seen);
            showPreview(seen, framing);
            return framing;
        }

        @Override
        public byte[] photograph() throws FaceException {
            return BuddyFaces.photograph(seen);
        }

        @Override
        public void save(String label) throws FaceException {
            awaitAnswer("Saving the face", answer -> BuddySDK.Vision.saveFace(seen, 0, label, answer));
        }

        @Override
        public byte[] wholePicture() {
            return wholeJpeg();
        }

        @Override
        public void pause(long milliseconds) throws FaceException {
            BuddyFaces.pause(milliseconds);
        }

        @Override
        public long now() {
            return SystemClock.elapsedRealtime();
        }
    }

    private static void awaitAnswer(String what, Consumer<IVisionRsp> call) throws FaceException {
        CountDownLatch answered = new CountDownLatch(1);
        AtomicReference<String> problem = new AtomicReference<>();
        IVisionRsp answer = new IVisionRsp.Stub() {
            @Override
            public void onSuccess(String message) {
                answered.countDown();
            }

            @Override
            public void onFailed(String error) {
                problem.set(error);
                answered.countDown();
            }
        };
        try {
            call.accept(answer);
            if (!answered.await(ANSWER_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new FaceException(what + " got no answer from the vision service");
            }
        } catch (RuntimeException error) {
            Log.w(TAG, what + " failed", error);
            throw new FaceException(what + " failed: " + error.getMessage());
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
            throw new FaceException("Interrupted");
        }
        if (problem.get() != null) {
            throw new FaceException(what + " failed: " + problem.get());
        }
    }
}
