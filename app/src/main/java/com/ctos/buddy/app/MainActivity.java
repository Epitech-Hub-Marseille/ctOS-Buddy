package com.ctos.buddy.app;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.Manifest;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;
import com.ctos.buddy.link.LinkConstants;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import com.bfr.buddysdk.BuddyActivity;
import com.ctos.buddy.link.RobotAttachment;
import com.ctos.buddy.link.ServerAddress;
import com.ctos.buddy.link.people.EnrolmentProgress;
import com.ctos.buddy.link.phone.PhoneStatus;
import com.ctos.buddy.link.sound.Effect;
import com.ctos.buddy.R;
import java.util.ArrayList;
import java.util.List;

/**
 * Status screen of the robot, in the style of the ctOS screens of Watch Dogs. Three states: a
 * connection window until the link is up, the robot profile while idle, and the override screen with
 * its activity log while someone controls the robot from the console. After a while with nothing
 * happening, StandbyScreen covers them.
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
    private StandbyScreen standby;
    /** True from the touch that ends standby until the finger lifts. */
    private boolean isWakingTouch;

    private final RobotAttachment<BuddyRobot> robotAttachment =
            new RobotAttachment<>(BuddyRobot::new, RobotHost::register, RobotHost::unregister);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // A display switched off by Android would not pass the waking touch on. StandbyScreen protects it.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        standby = new StandbyScreen(getWindow());
        View recordingIndicator = findViewById(R.id.indicator_recording);
        blink = ObjectAnimator.ofFloat(recordingIndicator, View.ALPHA, 1f, 0.15f);
        blink.setDuration(RECORDING_BLINK_MS);
        blink.setRepeatMode(ObjectAnimator.REVERSE);
        blink.setRepeatCount(Animation.INFINITE);

        setUpPairingControls();
        setUpWindowTabs();
        setUpCallAndConsentButtons();
        setUpCameraPreview();
        askForPermissions();
        startForegroundService(new Intent(this, LinkService.class));
    }

    /**
     * The camera turns the picture a quarter for the screen while the video sent to the console is
     * already upright, so the preview comes out sideways and squeezed. This turns it back, a quarter
     * counter-clockwise, and stretches it over the view again. Seen on the robot, not derived from the sensor data.
     */
    private static void turnPreviewUpright(TextureView preview, int width, int height) {
        Matrix matrix = new Matrix();
        matrix.setValues(new float[] {
                0, (float) width / height, 0,
                -(float) height / width, 0, height,
                0, 0, 1});
        preview.setTransform(matrix);
    }

    /** Hands the surface of the recognition view to the camera for as long as it exists. */
    private void setUpCameraPreview() {
        TextureView preview = findViewById(R.id.preview_camera);
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
                texture.setDefaultBufferSize(LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT);
                turnPreviewUpright(preview, width, height);
                CameraFeed.get().setPreview(new Surface(texture));
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
                texture.setDefaultBufferSize(LinkConstants.VIDEO_WIDTH, LinkConstants.VIDEO_HEIGHT);
                turnPreviewUpright(preview, width, height);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                CameraFeed.get().setPreview(null);
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture texture) {
            }
        });
    }

    private void setUpWindowTabs() {
        onPress(R.id.tab_log, Effect.CLICK, () -> LinkStatusStore.get().selectPicture(false));
        onPress(R.id.tab_picture, Effect.CLICK, () -> LinkStatusStore.get().selectPicture(true));
    }

    private void setUpCallAndConsentButtons() {
        onPress(R.id.button_hang_up, Effect.DENY, () -> startService(LinkService.hangUp(this)));
        onPress(R.id.button_accept, Effect.CONFIRM, () -> answerEnrolment(true));
        onPress(R.id.button_decline, Effect.DENY, () -> answerEnrolment(false));
        onPress(R.id.button_close, Effect.CLICK, () -> startService(LinkService.dismissEnrolment(this)));
        onPress(R.id.button_recognise, Effect.CLICK, () -> startService(LinkService.recognition(this, true)));
        onPress(R.id.button_recognition_close, Effect.CLICK, () -> startService(LinkService.recognition(this, false)));
        ((RecognitionView) findViewById(R.id.view_recognition)).setFollowListener(this::followFromScreen);
    }

    private void onPress(int viewId, Effect effect, Runnable action) {
        findViewById(viewId).setOnClickListener(view -> {
            RobotSounds.get(this).play(effect);
            action.run();
        });
    }

    private void followFromScreen(String personId) {
        RobotSounds.get(this).play(Effect.CLICK);
        startService(LinkService.follow(this, personId));
    }

    private void answerEnrolment(boolean isAccepted) {
        if (lastStatus != null && lastStatus.enrolment != null) {
            startService(LinkService.answerEnrolment(this, lastStatus.enrolment.personId, isAccepted));
        }
    }

    /**
     * Camera and microphone for video, sound and calls. Storage to delete the copy the vision service
     * keeps of removed faces. scripts/deploy.sh grants these, the dialog covers other installs.
     */
    private void askForPermissions() {
        List<String> missing = new ArrayList<>();
        for (String permission : new String[] {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO,
                Manifest.permission.WRITE_EXTERNAL_STORAGE}) {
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
        onPress(R.id.button_connect, Effect.CONFIRM, () -> startService(LinkService.pair(this, lastStatus.offerUrl)));
        // A long press, so that brushing the screen does not detach the robot from its server.
        findViewById(R.id.button_change_server).setOnLongClickListener(view -> {
            RobotSounds.get(this).play(Effect.DENY);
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
        standby.start();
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
        standby.stop();
        super.onStop();
    }

    /** The touch that wakes the screen goes no further: it must not press what was hidden. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            isWakingTouch = standby.isCovering();
        }
        standby.wake();
        return isWakingTouch || super.dispatchTouchEvent(event);
    }

    @Override
    public void onWake() {
        runOnUiThread(standby::wake);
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

    @Override
    public void onRecognitionPicture(RecognitionFrame frame) {
        runOnUiThread(() -> {
            ((RecognitionView) findViewById(R.id.view_recognition)).show(frame);
            renderRecognitionTexts(frame);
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
        renderRecognition(status.recognition);
        renderConsent(status);
        renderCall(status.phone);
        renderRecording(status.cameraActive, status.microphoneActive);
        standby.setInUse(isInUse(status));
    }

    /** Whatever the people near the robot must be able to see keeps the screen out of standby. */
    private static boolean isInUse(LinkStatus status) {
        return status.controller.active || status.cameraActive || status.microphoneActive || status.isParking
                || status.phone.isRinging() || status.phone.isInCall() || status.enrolment != null
                || status.progress != null || status.recognition != null;
    }

    private void renderRecognition(RecognitionFrame frame) {
        show(R.id.screen_recognition, frame != null);
        ((RecognitionView) findViewById(R.id.view_recognition)).show(frame);
        if (frame != null) {
            renderRecognitionTexts(frame);
        }
    }

    /** Following starts and ends between two pictures, without another change of the screen. */
    private void renderRecognitionTexts(RecognitionFrame frame) {
        boolean isFollowing = frame.followedName != null;
        String source;
        if (isFollowing && frame.operator != null) {
            source = getString(R.string.following_source, frame.followedName, frame.operator);
        } else if (isFollowing) {
            source = getString(R.string.following_local, frame.followedName);
        } else {
            source = frame.operator == null ? getString(R.string.recognition_local)
                    : getString(R.string.recognition_remote, frame.operator);
        }
        if (frame.isServerSilent) {
            source = getString(R.string.recognition_unanswered);
        }
        setText(R.id.text_recognition_source, source);
        setText(R.id.button_recognition_close,
                getString(isFollowing ? R.string.button_stop_following : R.string.button_close));
    }

    private void renderConsent(LinkStatus status) {
        renderProgress(status.progress);
        show(R.id.view_face, status.facePreview != null);
        ((FaceGuideView) findViewById(R.id.view_face)).show(status.facePreview);
        show(R.id.screen_consent, status.enrolment != null);
        if (status.enrolment != null) {
            setText(R.id.text_consent_question, getString(R.string.consent_question,
                    status.enrolment.requestedBy, status.enrolment.name, status.enrolment.role));
            setText(R.id.text_consent, getString(status.enrolment.isServerRecognised
                    ? R.string.consent_text_server : R.string.consent_text));
        }
    }

    /** After Accept: which step is running, what the person has to do, and how it ended. */
    private void renderProgress(EnrolmentProgress progress) {
        show(R.id.screen_progress, progress != null);
        if (progress == null) {
            return;
        }
        setText(R.id.text_progress_name, getString(R.string.progress_name, progress.name));
        setText(R.id.text_progress_steps, joinLines(progress.checklist()));
        setText(R.id.text_progress_instruction, progress.instruction);
        TextView instruction = findViewById(R.id.text_progress_instruction);
        instruction.setBackgroundResource(backgroundFor(progress.state));
        show(R.id.text_progress_seconds, progress.secondsLeft > 0);
        setText(R.id.text_progress_seconds, getString(R.string.progress_seconds, progress.secondsLeft));
        show(R.id.button_close, progress.isOver());
    }

    private static int backgroundFor(EnrolmentProgress.State state) {
        switch (state) {
            case DONE:
                return R.color.done;
            case FAILED:
                return R.color.band;
            default:
                return R.color.band_idle;
        }
    }

    /** On top of every screen: someone in the room must see that a call comes in or is running. */
    private void renderCall(PhoneStatus phone) {
        show(R.id.banner_call, phone.isRinging() || phone.isInCall());
        setText(R.id.text_call_title, getString(phone.isRinging() ? R.string.call_ringing : R.string.call_running));
        setText(R.id.text_caller, phone.detail);
        setText(R.id.button_hang_up, getString(phone.isRinging() ? R.string.button_decline : R.string.button_hang_up));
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
        show(R.id.button_recognise, !status.isParking);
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

    /** The status is drawn again and again, an animation is only started when it is new. */
    private static void showSentPicture(ImageView view, Drawable picture) {
        if (view.getDrawable() == picture) {
            return;
        }
        view.setImageDrawable(picture);
        if (picture instanceof Animatable) {
            ((Animatable) picture).start();
        }
    }

    /** The window holds the log, or the picture of the operator when its tab is selected. */
    private void renderWindow(LinkStatus status) {
        show(R.id.tab_picture, status.picture != null);
        show(R.id.image_picture, status.isPictureSelected);
        show(R.id.text_activity, !status.isPictureSelected);
        showSentPicture(findViewById(R.id.image_picture), status.picture);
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
