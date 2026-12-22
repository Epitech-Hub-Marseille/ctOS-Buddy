package com.ctos.buddy.app;

import android.graphics.drawable.Drawable;
import com.ctos.buddy.link.ControllerInfo;
import com.ctos.buddy.link.people.EnrolmentProgress;
import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.nav.MapPlan;
import com.ctos.buddy.link.nav.Pose;
import com.ctos.buddy.link.phone.PhoneStatus;
import java.util.Collections;
import java.util.List;

/** Immutable snapshot of what the screen shows. */
final class LinkStatus {
    enum Phase { STARTING, SETUP_REQUIRED, AWAITING_APPROVAL, CONNECTING, ONLINE, OFFLINE, REFUSED }

    static final int BATTERY_UNKNOWN = -1;

    final Phase phase;
    final String detail;
    final String serverUrl;
    final String deviceName;
    final String deviceId;
    final String fingerprint;
    final int batteryPercent;
    final ControllerInfo controller;
    /** Time of day the current control session started, empty while nobody is in control. */
    final String controlSince;
    final boolean cameraActive;
    final boolean microphoneActive;
    final boolean robotReady;
    /** Activity of the current control session, oldest first. */
    final List<String> activity;
    /** True while the robot has no server and an address can be typed. */
    final boolean isPairingAllowed;
    /** Server whose key was fetched and waits to be accepted, empty when there is none. */
    final String offerUrl;
    final String offerFingerprint;
    /** True when the server was entered on the screen and can be forgotten from there. */
    final boolean canChangeServer;
    /** True while the robot drives back to its base on its own. */
    final boolean isParking;
    final boolean isCharging;
    /** Picture the operator sent, null when there is none. */
    final Drawable picture;
    /** True while the window of the override screen shows the picture instead of the log. */
    final boolean isPictureSelected;
    final PhoneStatus phone;
    /** The building for the map screen, null until the server sent it. */
    final MapPlan plan;
    /** Where the robot believes it is. Unknown until it has a fix. */
    final Pose pose;
    /** What became of the wake-up button, null before it was pressed. */
    final AiRequestResult aiRequest;
    /** What became of the maintenance code typed last, null when none was. */
    final MaintenanceResult maintenance;
    /** "none", "ai-shutdown" or "lockdown": what the server declared. */
    final String emergency;
    /** The procedure somebody is about to enter the code of, with the time the warning came. Null before. */
    final String noticeKind;
    final long noticeAt;
    /** The consent question on the screen, null when there is none. */
    final EnrolmentRequest enrolment;
    /** The steps of an accepted enrolment, null when there is nothing to show. */
    final EnrolmentProgress progress;
    /** The camera picture while a face is being taken, otherwise null. */
    final FacePreview facePreview;
    /** What the recognition view shows, null while it is off. */
    final RecognitionFrame recognition;

    LinkStatus(Phase phase, String detail, String serverUrl, String deviceName, String deviceId, String fingerprint,
               int batteryPercent, ControllerInfo controller, String controlSince, boolean cameraActive,
               boolean robotReady, List<String> activity, boolean isPairingAllowed, String offerUrl,
               String offerFingerprint, boolean canChangeServer, boolean isParking, boolean isCharging,
               Drawable picture, boolean isPictureSelected, boolean microphoneActive, PhoneStatus phone,
               EnrolmentRequest enrolment, EnrolmentProgress progress, FacePreview facePreview,
               RecognitionFrame recognition, MapPlan plan, Pose pose, AiRequestResult aiRequest,
               MaintenanceResult maintenance, String emergency, String noticeKind, long noticeAt) {
        this.phase = phase;
        this.detail = detail;
        this.serverUrl = serverUrl;
        this.deviceName = deviceName;
        this.deviceId = deviceId;
        this.fingerprint = fingerprint;
        this.batteryPercent = batteryPercent;
        this.controller = controller;
        this.controlSince = controlSince;
        this.cameraActive = cameraActive;
        this.robotReady = robotReady;
        this.activity = Collections.unmodifiableList(activity);
        this.isPairingAllowed = isPairingAllowed;
        this.offerUrl = offerUrl;
        this.offerFingerprint = offerFingerprint;
        this.canChangeServer = canChangeServer;
        this.isParking = isParking;
        this.isCharging = isCharging;
        this.picture = picture;
        this.isPictureSelected = isPictureSelected;
        this.microphoneActive = microphoneActive;
        this.phone = phone;
        this.enrolment = enrolment;
        this.progress = progress;
        this.facePreview = facePreview;
        this.recognition = recognition;
        this.plan = plan;
        this.pose = pose;
        this.aiRequest = aiRequest;
        this.maintenance = maintenance;
        this.emergency = emergency;
        this.noticeKind = noticeKind;
        this.noticeAt = noticeAt;
    }
}
