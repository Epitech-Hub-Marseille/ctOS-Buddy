package com.ctos.buddy.app;

import android.graphics.drawable.Drawable;
import com.ctos.buddy.link.ControlActivityLog;
import com.ctos.buddy.link.ControllerInfo;
import com.ctos.buddy.link.ScreenContent;
import com.ctos.buddy.link.people.EnrolmentProgress;
import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.phone.PhoneStatus;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The service writes, the activity reads. Kept in memory on purpose: the screen only needs the
 * live state, and the service owns the real connection. Listeners are called on the writer's
 * thread, the activity hops to the main thread itself.
 */
final class LinkStatusStore {
    interface Listener {
        void onStatus(LinkStatus status);

        /** A new picture of the recognition view. Everything else is unchanged. */
        void onRecognitionPicture(RecognitionFrame frame);

        /** Something happened that leaves no lasting state, the screen must leave standby. */
        void onWake();
    }

    private static final LinkStatusStore INSTANCE = new LinkStatusStore();

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ControlActivityLog activity = new ControlActivityLog(System::currentTimeMillis);

    private LinkStatus.Phase phase = LinkStatus.Phase.STARTING;
    private String detail = "";
    private String serverUrl = "";
    private String deviceName = "";
    private String deviceId = "";
    private String fingerprint = "";
    private int batteryPercent = LinkStatus.BATTERY_UNKNOWN;
    private ControllerInfo controller = ControllerInfo.none();
    private String controlSince = "";
    private boolean cameraActive;
    private boolean microphoneActive;
    private boolean callMicrophoneActive;
    private boolean facesActive;
    private PhoneStatus phone = PhoneStatus.off();
    private EnrolmentRequest enrolment;
    private EnrolmentProgress progress;
    private FacePreview facePreview;
    private RecognitionFrame recognition;
    private boolean robotReady;
    private boolean isPairingAllowed;
    private String offerUrl = "";
    private String offerFingerprint = "";
    private boolean canChangeServer;
    private boolean isParking;
    private boolean isCharging;
    private final ScreenContent<Drawable> screenContent = new ScreenContent<>();

    static LinkStatusStore get() {
        return INSTANCE;
    }

    synchronized LinkStatus current() {
        return new LinkStatus(phase, detail, serverUrl, deviceName, deviceId, fingerprint, batteryPercent,
                controller, controlSince, cameraActive || facesActive, robotReady, activity.lines(), isPairingAllowed, offerUrl,
                offerFingerprint, canChangeServer, isParking, isCharging, screenContent.picture(),
                screenContent.isPictureSelected(), microphoneActive || callMicrophoneActive, phone, enrolment, progress, facePreview,
                recognition);
    }

    void addListener(Listener listener) {
        listeners.add(listener);
        listener.onStatus(current());
    }

    void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    void setPhase(LinkStatus.Phase newPhase, String newDetail) {
        synchronized (this) {
            phase = newPhase;
            detail = newDetail != null ? newDetail : "";
        }
        publish();
    }

    void setIdentity(String newServerUrl, String newDeviceName, String newDeviceId, String newFingerprint) {
        synchronized (this) {
            serverUrl = newServerUrl;
            deviceName = newDeviceName;
            deviceId = newDeviceId;
            fingerprint = newFingerprint;
        }
        publish();
    }

    void setPairingAllowed(boolean allowed) {
        synchronized (this) {
            isPairingAllowed = allowed;
        }
        publish();
    }

    /** The key waiting to be accepted, both empty when there is none, and what to tell the installer. */
    void setOffer(String url, String keyFingerprint, String message) {
        synchronized (this) {
            offerUrl = url;
            offerFingerprint = keyFingerprint;
            detail = message;
        }
        publish();
    }

    void setCanChangeServer(boolean allowed) {
        synchronized (this) {
            canChangeServer = allowed;
        }
        publish();
    }

    /** Back to the initial state, before connecting to another server. Robot readiness is kept. */
    void reset() {
        synchronized (this) {
            phase = LinkStatus.Phase.STARTING;
            detail = serverUrl = deviceName = deviceId = fingerprint = "";
            offerUrl = offerFingerprint = controlSince = "";
            isPairingAllowed = canChangeServer = cameraActive = microphoneActive = false;
            callMicrophoneActive = facesActive = false;
            phone = PhoneStatus.off();
            enrolment = null;
            progress = null;
            facePreview = null;
            recognition = null;
            controller = ControllerInfo.none();
            activity.onController(controller);
            screenContent.onController(controller);
        }
        publish();
    }

    void setBattery(int percent, boolean charging) {
        synchronized (this) {
            batteryPercent = percent;
            isCharging = charging;
        }
        publish();
    }

    void setController(ControllerInfo newController) {
        synchronized (this) {
            if (!newController.active) {
                controlSince = "";
            } else if (!controller.active) {
                controlSince = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
            }
            controller = newController;
            activity.onController(newController);
            screenContent.onController(newController);
        }
        publish();
    }

    void setCameraActive(boolean active) {
        synchronized (this) {
            cameraActive = active;
        }
        publish();
    }

    void setMicrophoneActive(boolean active) {
        synchronized (this) {
            microphoneActive = active;
        }
        publish();
    }

    void setCallMicrophoneActive(boolean active) {
        synchronized (this) {
            callMicrophoneActive = active;
        }
        publish();
    }

    /** True while face recognition looks through the camera. */
    void setFacesActive(boolean active) {
        synchronized (this) {
            facesActive = active;
        }
        publish();
    }

    void setPhone(PhoneStatus newPhone) {
        synchronized (this) {
            phone = newPhone;
        }
        publish();
    }

    void setEnrolment(EnrolmentRequest question) {
        synchronized (this) {
            enrolment = question;
        }
        publish();
    }

    void setFacePreview(FacePreview preview) {
        synchronized (this) {
            facePreview = preview;
        }
        publish();
    }

    /** Null takes the recognition view off the screen. */
    void setRecognition(RecognitionFrame frame) {
        synchronized (this) {
            recognition = frame;
        }
        publish();
    }

    /**
     * The next picture of a view already on the screen. Apart from the other changes, because
     * drawing the whole screen again for each of many pictures a second would slow the view down.
     */
    void setRecognitionPicture(RecognitionFrame frame) {
        synchronized (this) {
            recognition = frame;
        }
        for (Listener listener : listeners) {
            listener.onRecognitionPicture(frame);
        }
    }

    void setEnrolmentProgress(EnrolmentProgress newProgress) {
        synchronized (this) {
            progress = newProgress;
        }
        publish();
    }

    void setParking(boolean parking) {
        synchronized (this) {
            isParking = parking;
        }
        publish();
    }

    void setRobotReady(boolean ready) {
        synchronized (this) {
            robotReady = ready;
        }
        publish();
    }

    void showPicture(Drawable picture) {
        if (screenContent.showPicture(picture)) {
            addEvent("Picture received");
        }
    }

    void removePicture() {
        screenContent.removePicture();
        publish();
    }

    /** The person at the robot switches between the picture and the log. */
    void selectPicture(boolean wantsPicture) {
        screenContent.select(wantsPicture);
        publish();
    }

    void wake() {
        for (Listener listener : listeners) {
            listener.onWake();
        }
    }

    void commandReceived(String action, boolean isLiveControl) {
        wake();
        activity.commandReceived(action, isLiveControl);
        publish();
    }

    void commandSucceeded(String action) {
        activity.commandSucceeded(action);
        publish();
    }

    void commandFailed(String action, String message) {
        activity.commandFailed(action, message);
        publish();
    }

    /** Recorded only during a control session, see ControlActivityLog. */
    void addEvent(String text) {
        activity.event(text);
        publish();
    }

    private void publish() {
        LinkStatus snapshot = current();
        for (Listener listener : listeners) {
            listener.onStatus(snapshot);
        }
    }
}
