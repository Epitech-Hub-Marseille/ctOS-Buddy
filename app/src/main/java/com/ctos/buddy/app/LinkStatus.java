package com.ctos.buddy.app;

import android.graphics.Bitmap;
import com.ctos.buddy.link.ControllerInfo;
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
    final Bitmap picture;
    /** True while the window of the override screen shows the picture instead of the log. */
    final boolean isPictureSelected;

    LinkStatus(Phase phase, String detail, String serverUrl, String deviceName, String deviceId, String fingerprint,
               int batteryPercent, ControllerInfo controller, String controlSince, boolean cameraActive,
               boolean robotReady, List<String> activity, boolean isPairingAllowed, String offerUrl,
               String offerFingerprint, boolean canChangeServer, boolean isParking, boolean isCharging,
               Bitmap picture, boolean isPictureSelected, boolean microphoneActive) {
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
    }
}
