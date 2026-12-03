package com.ctos.buddy.app;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.animation.Animation;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import com.bfr.buddysdk.BuddyActivity;
import com.ctos.buddy.link.RobotAttachment;
import com.ctos.buddy.link.ServerAddress;
import com.ctos.buddy.R;
import java.util.ArrayList;
import java.util.List;

/**
 * Status screen of the robot, in the style of the ctOS screens of Watch Dogs. Three states: a
 * connection window until the link is up, the robot profile while idle, and the override screen with
 * its activity log while someone controls the robot from the console.
 *
 * The layout is fully opaque, so it covers BuddyCore's face (the guide says the face only shows
 * through a transparent app) and we deliberately do not call setViewAsFace. The screen only shows
 * state kept by LinkService, it never talks to the server.
 */
public class MainActivity extends BuddyActivity implements LinkStatusStore.Listener {
    private static final long RECORDING_BLINK_MS = 700;
    private static final int PERMISSION_REQUEST = 1;

    private ObjectAnimator blink;
    private EditText hostField;
    private LinkStatus lastStatus;
    private boolean isTypingHost;

    private final RobotAttachment<BuddyRobot> robotAttachment =
            new RobotAttachment<>(BuddyRobot::new, RobotHost::register, RobotHost::unregister);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        View recordingIndicator = findViewById(R.id.indicator_recording);
        blink = ObjectAnimator.ofFloat(recordingIndicator, View.ALPHA, 1f, 0.15f);
        blink.setDuration(RECORDING_BLINK_MS);
        blink.setRepeatMode(ObjectAnimator.REVERSE);
        blink.setRepeatCount(Animation.INFINITE);

        setUpPairingControls();
        setUpWindowTabs();
        askForCapturePermissions();
        startForegroundService(new Intent(this, LinkService.class));
    }

    private void setUpWindowTabs() {
        findViewById(R.id.tab_log).setOnClickListener(view -> LinkStatusStore.get().selectPicture(false));
        findViewById(R.id.tab_picture).setOnClickListener(view -> LinkStatusStore.get().selectPicture(true));
    }

    /** For the video and its sound. scripts/deploy.sh grants these, the dialog covers other installs. */
    private void askForCapturePermissions() {
        List<String> missing = new ArrayList<>();
        for (String permission : new String[] {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                missing.add(permission);
            }
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), PERMISSION_REQUEST);
        }
    }

    /** The key is fetched as soon as the address is entered: the Done key, or leaving the field. */
    private void setUpPairingControls() {
        hostField = findViewById(R.id.field_host);
        hostField.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            hostField.clearFocus();
            InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            keyboard.hideSoftInputFromWindow(hostField.getWindowToken(), 0);
            return true;
        });
        hostField.setOnFocusChangeListener((view, hasFocus) -> {
            if (!hasFocus && isTypingHost && hostField.length() > 0) {
                startService(LinkService.fetchKey(this, hostField.getText().toString()));
            }
        });
        hostField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                renderConnectButton();
            }
        });
        findViewById(R.id.button_connect).setOnClickListener(view -> startService(LinkService.pair(this, lastStatus.offerUrl)));
        // A long press, so that brushing the screen does not detach the robot from its server.
        findViewById(R.id.button_change_server).setOnLongClickListener(view -> {
            startService(LinkService.forget(this));
            return true;
        });
    }

    /** Called when the SDK is ready. The robot is handed to the service from here, never earlier. */
    @Override
    public void onSDKReady() {
        robotAttachment.onSdkReady();
    }

    @Override
    protected void onStart() {
        super.onStart();
        LinkStatusStore.get().addListener(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        robotAttachment.onResume();
    }

    @Override
    protected void onPause() {
        // The SDK must not be used from onPause on (guide, section 6), so the robot is released first.
        robotAttachment.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        LinkStatusStore.get().removeListener(this);
        super.onStop();
    }

    @Override
    public void onStatus(final LinkStatus status) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                render(status);
            }
        });
    }

    private void render(LinkStatus status) {
        lastStatus = status;
        boolean isOnline = status.phase == LinkStatus.Phase.ONLINE;
        show(R.id.screen_connect, !isOnline);
        show(R.id.screen_profile, isOnline);
        if (isOnline) {
            renderSystemBar(status);
            renderHeader(status.controller.active);
            show(R.id.panel_idle, !status.controller.active);
            show(R.id.panel_override, status.controller.active);
            if (status.controller.active) {
                renderOverride(status);
            } else {
                renderIdle(status);
            }
        } else {
            renderConnection(status);
        }
        renderRecording(status.cameraActive, status.microphoneActive);
    }

    private void renderConnection(LinkStatus status) {
        renderHostField(status);
        show(R.id.row_server_key, status.isPairingAllowed);
        show(R.id.row_device, !status.isPairingAllowed);
        show(R.id.row_key, !status.isPairingAllowed);
        show(R.id.button_change_server, status.canChangeServer);
        setText(R.id.field_server_key, orDash(status.offerFingerprint));
        setText(R.id.field_device, orDash(status.deviceId));
        setText(R.id.field_key, orDash(status.fingerprint));
        setText(R.id.text_phase, describe(status.phase));
        setText(R.id.text_detail, status.detail);
        renderConnectButton();
    }

    /** Editable only while there is no server. While it is, renders must not overwrite what is typed. */
    private void renderHostField(LinkStatus status) {
        if (status.isPairingAllowed != isTypingHost) {
            isTypingHost = status.isPairingAllowed;
            hostField.setText("");
            hostField.setEnabled(isTypingHost);
        }
        if (!isTypingHost) {
            hostField.setText(status.serverUrl);
        }
    }

    /** Connect is offered only while the shown key belongs to the address still in the field. */
    private void renderConnectButton() {
        boolean isOfferCurrent = lastStatus != null && lastStatus.isPairingAllowed
                && !lastStatus.offerUrl.isEmpty() && lastStatus.offerUrl.equals(typedServerUrl());
        show(R.id.button_connect, isOfferCurrent);
        show(R.id.text_phase, !isOfferCurrent);
    }

    private String typedServerUrl() {
        try {
            return ServerAddress.normalize(hostField.getText().toString());
        } catch (IllegalArgumentException incomplete) {
            return "";
        }
    }

    private void renderSystemBar(LinkStatus status) {
        int label = status.isCharging ? R.string.system_bar_charging : R.string.system_bar;
        setText(R.id.text_system_bar, getString(label, battery(status)));
    }

    private void renderHeader(boolean isControlled) {
        findViewById(R.id.header_band)
                .setBackgroundResource(isControlled ? R.color.band : R.color.band_idle);
    }

    private void renderIdle(LinkStatus status) {
        setText(R.id.field_name, orDash(status.deviceName));
        setText(R.id.field_device_id, orDash(status.deviceId));
        setText(R.id.field_server, orDash(status.serverUrl));
        setText(R.id.field_robot, robotState(status));
        int note = status.cameraActive ? R.string.link_watched : R.string.link_secured;
        setText(R.id.text_link_note, getString(status.isParking ? R.string.link_parking : note));
        setText(R.id.text_battery, battery(status));
        renderChargingColors(status.isCharging);
        ((RingView) findViewById(R.id.ring_battery)).setLevel(status.batteryPercent, status.isCharging);
    }

    private void renderOverride(LinkStatus status) {
        setText(R.id.field_controller, status.controller.userName);
        setText(R.id.field_role, status.controller.role);
        setText(R.id.field_since, status.controlSince);
        setText(R.id.field_override_robot, robotState(status));
        setText(R.id.text_activity, joinLines(status.activity));
        renderWindow(status);
    }

    private void renderChargingColors(boolean isCharging) {
        setText(R.id.text_battery_title, getString(isCharging ? R.string.battery_charging : R.string.battery_title));
        int color = getColor(isCharging ? R.color.charging : R.color.text);
        ((TextView) findViewById(R.id.text_battery_title)).setTextColor(color);
        ((TextView) findViewById(R.id.text_battery)).setTextColor(color);
    }

    /** The window holds the log, or the picture of the operator when its tab is selected. */
    private void renderWindow(LinkStatus status) {
        show(R.id.tab_picture, status.picture != null);
        show(R.id.image_picture, status.isPictureSelected);
        show(R.id.text_activity, !status.isPictureSelected);
        ((ImageView) findViewById(R.id.image_picture)).setImageBitmap(status.picture);
        int selected = status.isPictureSelected ? R.id.tab_picture : R.id.tab_log;
        for (int tab : new int[] {R.id.tab_log, R.id.tab_picture}) {
            findViewById(tab).setBackgroundResource(tab == selected ? R.color.window : R.color.tab_idle);
        }
    }

    /** Red dot on whenever picture or sound are being captured, blinking so it is hard to miss. */
    private void renderRecording(boolean cameraActive, boolean microphoneActive) {
        View indicator = findViewById(R.id.indicator_recording);
        boolean isCapturing = cameraActive || microphoneActive;
        show(R.id.indicator_recording, isCapturing);
        int label = !microphoneActive ? R.string.recording
                : cameraActive ? R.string.recording_with_sound : R.string.recording_sound;
        setText(R.id.text_recording, getString(label));
        if (isCapturing && !blink.isRunning()) {
            blink.start();
        } else if (!isCapturing) {
            blink.cancel();
            indicator.setAlpha(1f);
        }
    }

    private String describe(LinkStatus.Phase phase) {
        switch (phase) {
            case ONLINE:
                return getString(R.string.phase_online);
            case CONNECTING:
                return getString(R.string.phase_connecting);
            case AWAITING_APPROVAL:
                return getString(R.string.phase_awaiting);
            case SETUP_REQUIRED:
                return getString(R.string.phase_setup);
            case REFUSED:
                return getString(R.string.phase_refused);
            case OFFLINE:
                return getString(R.string.phase_offline);
            default:
                return getString(R.string.phase_starting);
        }
    }

    private String robotState(LinkStatus status) {
        return getString(status.robotReady ? R.string.robot_ready : R.string.robot_not_ready);
    }

    private String battery(LinkStatus status) {
        return status.batteryPercent == LinkStatus.BATTERY_UNKNOWN ? "-" : status.batteryPercent + " %";
    }

    private void setText(int viewId, String text) {
        ((TextView) findViewById(viewId)).setText(text);
    }

    private void show(int viewId, boolean isVisible) {
        findViewById(viewId).setVisibility(isVisible ? View.VISIBLE : View.GONE);
    }

    private static String orDash(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static String joinLines(List<String> lines) {
        StringBuilder text = new StringBuilder();
        for (String line : lines) {
            text.append(line).append('\n');
        }
        return text.toString();
    }
}
