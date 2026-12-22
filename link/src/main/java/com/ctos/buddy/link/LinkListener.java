package com.ctos.buddy.link;

import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.people.FaceObservation;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.people.ProfileCard;
import com.ctos.buddy.link.phone.PhoneAccount;
import java.util.List;

/** Link events for the UI and the robot. Callbacks arrive on link threads, not the Android main thread. */
public interface LinkListener {
    enum State { CONNECTING, READY, CLOSED }

    void onStateChange(State state, String detail);

    /** The server announces who controls the robot, or that nobody does. */
    void onController(ControllerInfo controller);

    /** A command arrived. Live control arrives many times a second. */
    void onCommandReceived(String action, boolean isLiveControl);

    /** An order finished successfully. */
    void onCommandSucceeded(String action);

    /** A command failed on the robot. Shown in the activity log of the screen. */
    void onCommandError(String action, String message);

    /** The operator sent a JPEG for the screen, or null to remove it. */
    void onScreenImage(byte[] jpeg);

    /** A piece of what the operator is saying right now, PCM as in LinkConstants. */
    void onSpeech(byte[] pcm);

    /** The operator played a sound clip, whole. */
    void onSoundClip(byte[] pcm);

    /** The server announces something, whole. Played as the sound settings of the robot allow. */
    void onAnnouncement(byte[] pcm);

    /** Silence the speaker: the operator asked, or the link dropped. */
    void onAudioStop();

    /** Someone is watching in the console: stream video and sound. Repeated when another watcher joins. */
    void onVideoStart(int framesPerSecond);

    /** Nobody is watching any more, or the link dropped. */
    void onVideoStop();

    /** The SIP account to register, or null to switch the telephone off. */
    void onPhoneAccount(PhoneAccount account);

    /** Ask the person in front of the robot whether it may learn their face. */
    void onEnrolmentRequest(EnrolmentRequest request);

    /** Everyone whose face the robot may keep. */
    void onPeople(List<Person> people);

    /** What may be shown about one of those people. Follows onPeople. */
    void onPersonCard(String personId, ProfileCard card);

    /** Whether the connected server recognises faces in pictures sent to it. False once disconnected. */
    void onServerRecognition(boolean isOffered);

    /** The answer to a picture sent for recognition. */
    void onFacesSeen(int ref, boolean isFailed, List<FaceObservation> faces);

    /** The building for the map screen. Sent after every connection. */
    default void onMapPlan(com.ctos.buddy.link.nav.MapPlan plan) {
    }

    /**
     * The answer to the wake-up button.
     *
     * @param status sent, none or wait
     * @param listeners how many AIs it was written to, with sent
     * @param waitSeconds how long until another request is accepted, with wait
     */
    default void onAiRequested(String status, int listeners, int waitSeconds) {
    }

    /**
     * The answer to a maintenance code typed on the robot.
     *
     * @param name who the code belongs to, with ok
     * @param waitSeconds with a lock-out: how long until codes are looked at again
     */
    default void onMaintenanceChecked(boolean isOk, String name, int waitSeconds) {
    }

    /**
     * The emergency of the server (decision 0028): "none", "ai-shutdown" or "lockdown". Sent on connecting
     * and whenever it changes. The robot shows the message and plays the alarm until "none".
     */
    default void onEmergency(String kind) {
    }

    /** Somebody is about to enter the code of this procedure ("ai-shutdown" or "lockdown"). Nothing has happened yet. */
    default void onEmergencyNotice(String kind) {
    }

    /** An admin removed this robot from the server, nothing it was entrusted with may stay. */
    void onRevoked();
}
