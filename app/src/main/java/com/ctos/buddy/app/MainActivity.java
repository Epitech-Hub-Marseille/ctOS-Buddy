package com.ctos.buddy.app;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.Manifest;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.SeekBar;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;
import com.ctos.buddy.link.ControllerInfo;
import com.ctos.buddy.link.LinkConstants;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.bfr.buddysdk.BuddyActivity;
import com.ctos.buddy.link.RobotAttachment;
import com.ctos.buddy.link.nav.MapPlan;
import com.ctos.buddy.link.nav.Pose;
import com.ctos.buddy.link.ServerAddress;
import com.ctos.buddy.link.people.EnrolmentProgress;
import com.ctos.buddy.link.phone.PhoneStatus;
import com.ctos.buddy.link.phone.SipPhone;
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
    private ObjectAnimator agentBlink;
    private EditText hostField;
    private LinkStatus lastStatus;
    private boolean isTypingHost;
    /** The rail tiles that are pages, and the page each one shows. People is not one: it opens the camera. */
    private static final int[] RAIL_PAGES = {R.id.rail_menu, R.id.rail_status, R.id.rail_details, R.id.rail_call, R.id.rail_map, R.id.rail_ai, R.id.rail_prefs};
    private static final int[] PAGES = {R.id.page_menu, R.id.page_status, R.id.page_details, R.id.page_call, R.id.page_map, R.id.page_ai, R.id.page_prefs};
    private static final String KEYS = "123456789*0#";
    private static final int MAX_NUMBER_LENGTH = 32;
    /** The answer to the wake-up button is only news for this long. */
    private static final long AI_RESULT_SHOWN_MS = 60_000;

    /** The page of the idle screen picked on the side rail. Only the screen knows it, it is not link state. */
    private int idlePage = R.id.rail_menu;
    private final StringBuilder number = new StringBuilder();
    /** The level picked on the map. Null follows the robot. */
    private String mapLevel;
    private MapPlan shownPlan;
    private PhoneStatus lastPhone = PhoneStatus.off();
    private StandbyScreen standby;
    private static final long NOTICE_SHOWN_MS = 20_000;
    private PreferencesPanel preferencesPanel;
    /** The keys pressed in the running call, shown on a line of their own below the number. */
    private final StringBuilder digitsSent = new StringBuilder();
    /** Only answers newer than the activity count, so an old unlock is never replayed. */
    private long lastMaintenanceAt = System.currentTimeMillis();
    private final Handler lockTimer = new Handler(Looper.getMainLooper());
    private final Runnable lockCheck = new Runnable() {
        @Override
        public void run() {
            preferencesPanel.checkIdle(idlePage == R.id.rail_prefs);
            lockTimer.postDelayed(this, 5_000);
        }
    };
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
        standby.setIdleMinutes(AppPreferences.get().standbyMinutes());
        View recordingIndicator = findViewById(R.id.indicator_recording);
        blink = ObjectAnimator.ofFloat(recordingIndicator, View.ALPHA, 1f, 0.15f);
        blink.setDuration(RECORDING_BLINK_MS);
        blink.setRepeatMode(ObjectAnimator.REVERSE);
        blink.setRepeatCount(Animation.INFINITE);
        agentBlink = ObjectAnimator.ofFloat(findViewById(R.id.indicator_agent), View.ALPHA, 1f, 0.15f);
        agentBlink.setDuration(RECORDING_BLINK_MS);
        agentBlink.setRepeatMode(ObjectAnimator.REVERSE);
        agentBlink.setRepeatCount(Animation.INFINITE);

        setUpPairingControls();
        setUpWindowTabs();
        setUpSideRail();
        setUpVolume();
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

    /** Status and Details are pages, People opens the camera and never stays selected. */
    private void setUpSideRail() {
        for (int item : RAIL_PAGES) {
            onPress(item, item == R.id.rail_menu ? Effect.MENU_OPEN : item == R.id.rail_map ? Effect.SCAN : Effect.PAGE_OPEN, () -> {
                idlePage = item;
                renderIdlePage();
                if (lastStatus != null) {
                    renderIdlePages(lastStatus);
                }
            });
        }
        setUpKeypad();
        onPress(R.id.button_ai, Effect.AI_CALL, () -> startService(LinkService.requestAi(this)));
        renderIdlePage();
    }

    /** The volume slider of the status page. It plays a click when let go, to hear the new level. */
    private void setUpVolume() {
        SeekBar bar = findViewById(R.id.seek_volume);
        bar.setProgress(AppPreferences.get().volumePercent());
        setText(R.id.text_volume, bar.getProgress() + "%");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean isFromUser) {
                setText(R.id.text_volume, progress + "%");
                if (isFromUser) {
                    AppPreferences.get().setVolumePercent(progress);
                    if (lastStatus != null) {
                        renderFacts(lastStatus);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                RobotSounds.get(MainActivity.this).play(Effect.CLICK);
            }
        });
        SeekBar callBar = findViewById(R.id.seek_call_volume);
        callBar.setProgress(AppPreferences.get().callVolumePercent());
        setText(R.id.text_call_volume, callBar.getProgress() + "%");
        callBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean isFromUser) {
                setText(R.id.text_call_volume, progress + "%");
                if (isFromUser) {
                    AppPreferences.get().setCallVolumePercent(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        preferencesPanel = new PreferencesPanel(this, findViewById(R.id.page_prefs),
                () -> standby.setIdleMinutes(AppPreferences.get().standbyMinutes()));
    }

    private void renderIdlePage() {
        // Leaving the page locks it again.
        if (preferencesPanel != null && idlePage != R.id.rail_prefs) {
            preferencesPanel.lock();
        }
        for (int index = 0; index < RAIL_PAGES.length; index++) {
            show(PAGES[index], idlePage == RAIL_PAGES[index]);
            findViewById(RAIL_PAGES[index]).setSelected(idlePage == RAIL_PAGES[index]);
        }
    }

    /** Twelve keys in four rows, the display above them and the call button below. */
    private void setUpKeypad() {
        LinearLayout keypad = findViewById(R.id.keypad);
        int keySize = Math.round(34 * getResources().getDisplayMetrics().density);
        int gap = Math.round(getResources().getDisplayMetrics().density);
        for (int row = 0; row < 4; row++) {
            LinearLayout line = new LinearLayout(this);
            for (int column = 0; column < 3; column++) {
                String key = String.valueOf(KEYS.charAt(row * 3 + column));
                TextView view = new TextView(this, null, 0, R.style.DialKey);
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, keySize, 1);
                size.setMargins(gap, gap, gap, gap);
                view.setLayoutParams(size);
                view.setText(key);
                view.setOnClickListener(pressed -> {
                    RobotSounds.get(this).play(Effect.KEY);
                    if (lastPhone.isInCall()) {
                        // On the line a key is for the menu of the answering machine, not for the number.
                        digitsSent.append(key);
                        setText(R.id.text_digits, digitsSent.toString());
                        startService(LinkService.sendDigit(this, key.charAt(0)));
                    } else if (number.length() < MAX_NUMBER_LENGTH && !isCallRunning()) {
                        number.append(key);
                        renderNumber();
                    }
                });
                line.addView(view);
            }
            keypad.addView(line);
        }
        View erase = findViewById(R.id.key_erase);
        erase.setOnClickListener(pressed -> {
            RobotSounds.get(this).play(Effect.KEY);
            if (number.length() > 0 && !isCallRunning()) {
                number.setLength(number.length() - 1);
                renderNumber();
            }
        });
        // A long press wipes the whole number.
        erase.setOnLongClickListener(pressed -> {
            number.setLength(0);
            renderNumber();
            return true;
        });
        findViewById(R.id.button_dial).setOnClickListener(pressed -> {
            if (isCallRunning()) {
                RobotSounds.get(this).play(Effect.CLICK);
                startService(LinkService.hangUp(this));
            } else if (number.length() > 0) {
                RobotSounds.get(this).play(Effect.DIAL);
                startService(LinkService.dial(this, number.toString()));
            }
        });
    }

    private boolean isCallRunning() {
        return lastPhone.isDialing() || lastPhone.isInCall();
    }

    private void renderNumber() {
        setText(R.id.text_number, isCallRunning() ? lastPhone.detail : number.toString());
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
        lockTimer.postDelayed(lockCheck, 5_000);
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
        lockTimer.removeCallbacks(lockCheck);
        preferencesPanel.lock();
        super.onStop();
    }

    /** The touch that wakes the screen goes no further: it must not press what was hidden. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        preferencesPanel.touched();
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
            // An agent only gets the pin, unless it sent a picture meant to be seen.
            boolean isOverridden = status.controller.isPersonInControl()
                    || (status.controller.active && status.picture != null);
            renderHeader(isOverridden);
            show(R.id.panel_idle, !isOverridden);
            show(R.id.rail, !isOverridden);
            show(R.id.panel_override, isOverridden);
            renderAgentPin(status.controller);
            if (isOverridden) {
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
        renderEmergency(status);
        renderNotice(status);
        standby.setInUse(isInUse(status) || !"none".equals(status.emergency));
    }

    /** Whatever the people near the robot must be able to see keeps the screen out of standby. */
    private static boolean isInUse(LinkStatus status) {
        return status.controller.active || status.cameraActive || status.microphoneActive || status.isParking
                || status.phone.isRinging() || status.phone.isDialing() || status.phone.isInCall() || status.enrolment != null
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

    /**
     * The server declared an emergency, dressed like the alerts of SmartCampus. The AI isolation is a compact band
     * across the top that leaves the rest of the screen usable, the lockdown covers everything and adds the steps.
     * Both have a sign on each side of the word, which blink in turns.
     */
    private void renderEmergency(LinkStatus status) {
        String kind = status.emergency;
        boolean isLockdown = "lockdown".equals(kind);
        boolean isIsolation = "ai-shutdown".equals(kind);
        View overlay = findViewById(R.id.screen_emergency);
        show(R.id.screen_emergency, isLockdown || isIsolation);
        overlay.setClickable(isLockdown);
        if (!isLockdown && !isIsolation) {
            return;
        }
        View card = findViewById(R.id.card_emergency);
        android.widget.FrameLayout.LayoutParams size = (android.widget.FrameLayout.LayoutParams) card.getLayoutParams();
        float density = getResources().getDisplayMetrics().density;
        size.height = isLockdown ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        // The band sits in the middle of the screen with the same space on every side.
        size.topMargin = 0;
        size.leftMargin = size.rightMargin = isLockdown ? 0 : Math.round(0.22f * getResources().getDisplayMetrics().widthPixels);
        size.gravity = android.view.Gravity.CENTER_VERTICAL;
        card.setLayoutParams(size);
        View frame = findViewById(R.id.frame_emergency);
        android.widget.FrameLayout.LayoutParams inner = (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
        inner.height = isLockdown ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        frame.setLayoutParams(inner);
        int pad = Math.round((isLockdown ? 22 : 26) * density);
        // The header with the logo is pinned to the top of the card, so the content leaves room for it.
        frame.setPadding(pad, Math.round((isLockdown ? 12 : 64) * density), pad, Math.round((isLockdown ? 10 : 24) * density));
        ((LinearLayout) frame).setGravity(isLockdown ? android.view.Gravity.CENTER : android.view.Gravity.CENTER_HORIZONTAL);
        setText(R.id.text_emergency_device, "NODE " + orDash(status.deviceName).toUpperCase(java.util.Locale.ROOT));
        setText(R.id.text_emergency_title, getString(isLockdown ? R.string.lockdown_title : R.string.emergency_title));
        setText(R.id.text_emergency_line, getString(isLockdown ? R.string.lockdown_line : R.string.emergency_isolation));
        setText(R.id.text_emergency_detail, isLockdown ? getString(R.string.lockdown_detail) : "");
        show(R.id.text_emergency_detail, isLockdown);
        setText(R.id.text_emergency_note, isLockdown ? "" : getString(R.string.emergency_isolation_note));
        show(R.id.text_emergency_note, isIsolation);
        show(R.id.part_emergency_steps, isLockdown);
        int icon = isLockdown ? R.drawable.ic_lock : R.drawable.ic_link_off;
        ((ImageView) findViewById(R.id.icon_emergency_left)).setImageResource(icon);
        ((ImageView) findViewById(R.id.icon_emergency_right)).setImageResource(icon);
        if (isLockdown) {
            fillSteps();
        }
    }

    /** What the lockdown cut, as lines of a terminal: the tag in the colour of its state, then the words. */
    private void fillSteps() {
        LinearLayout steps = findViewById(R.id.list_emergency_steps);
        if (steps.getChildCount() > 0) {
            return;
        }
        int[] lines = {R.string.lockdown_step_1, R.string.lockdown_step_2, R.string.lockdown_step_3, R.string.lockdown_step_4};
        int[] tagColors = {0xFF3DDC84, 0xFFFF2D3F, 0xFFFF2D3F, 0xFFFFFF55};
        for (int index = 0; index < lines.length; index++) {
            String text = getString(lines[index]);
            int tagEnd = text.indexOf(']') + 1;
            android.text.SpannableString spanned = new android.text.SpannableString(text);
            spanned.setSpan(new android.text.style.ForegroundColorSpan(tagColors[index]), 0, tagEnd, 0);
            spanned.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.text)), tagEnd, text.length(), 0);
            TextView line = new TextView(this);
            line.setText(spanned);
            line.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
            line.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
            line.setPadding(0, Math.round(2 * getResources().getDisplayMetrics().density), 0, 0);
            steps.addView(line);
        }
    }

    /** Somebody opened an emergency procedure: a red band above everything, for twenty seconds, that leaves the rest usable. */
    private void renderNotice(LinkStatus status) {
        long age = System.currentTimeMillis() - status.noticeAt;
        boolean isShown = status.noticeKind != null && age >= 0 && age < NOTICE_SHOWN_MS && "none".equals(status.emergency);
        show(R.id.banner_notice, isShown);
        if (isShown) {
            boolean isLockdown = "lockdown".equals(status.noticeKind);
            setText(R.id.text_notice_line, getString(isLockdown ? R.string.notice_lockdown : R.string.notice_isolation));
            lockTimer.removeCallbacks(hideNotice);
            lockTimer.postDelayed(hideNotice, NOTICE_SHOWN_MS - age);
        }
    }

    private final Runnable hideNotice = () -> {
        if (lastStatus != null) {
            renderNotice(lastStatus);
        }
    };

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
        // The call page has its own number, state and button for a call the person placed there.
        boolean isOnCallPage = idlePage == R.id.rail_call && findViewById(R.id.page_call).getVisibility() == View.VISIBLE
                && findViewById(R.id.rail).getVisibility() == View.VISIBLE;
        show(R.id.banner_call, phone.isRinging() || ((phone.isDialing() || phone.isInCall()) && !isOnCallPage));
        int title = phone.isRinging() ? R.string.call_ringing : phone.isDialing() ? R.string.call_calling : R.string.call_running;
        setText(R.id.text_call_title, getString(title));
        setText(R.id.text_caller, phone.detail);
        int button = phone.isRinging() ? R.string.button_decline : phone.isDialing() ? R.string.button_cancel_call : R.string.button_hang_up;
        setText(R.id.button_hang_up, getString(button));
        playCallEffects(phone);
        lastPhone = phone;
    }

    /** What the person at the robot hears when a call ends or does not happen, whoever ended it. */
    private void playCallEffects(PhoneStatus phone) {
        boolean isEnded = lastPhone.isInCall() && !phone.isInCall();
        boolean isFailed = phone.state == SipPhone.State.FAILED && lastPhone.state != SipPhone.State.FAILED && lastPhone.isDialing();
        if (isEnded) {
            RobotSounds.get(this).play(Effect.CALL_ENDED);
        } else if (isFailed) {
            RobotSounds.get(this).play(Effect.DENY);
        }
    }

    /** The pages of the side rail. Drawn on every status, they are cheap and the page may change at any time. */
    private void renderIdlePages(LinkStatus status) {
        if (status.maintenance != null && status.maintenance.at > lastMaintenanceAt) {
            lastMaintenanceAt = status.maintenance.at;
            preferencesPanel.onResult(status.maintenance);
        }
        renderCallPage(status.phone);
        renderMapPage(status);
        renderAiPage(status.aiRequest);
    }

    private void renderCallPage(PhoneStatus phone) {
        boolean isRunning = phone.isDialing() || phone.isInCall();
        String state;
        switch (phone.state) {
            case REGISTERED:
                state = getString(R.string.phone_ready);
                break;
            case REGISTERING:
                state = getString(R.string.phone_registering);
                break;
            case DIALING:
                state = getString(R.string.phone_dialing, phone.detail);
                break;
            case IN_CALL:
                state = getString(R.string.phone_in_call, phone.detail);
                break;
            case RINGING:
                state = getString(R.string.phone_ringing, phone.detail);
                break;
            case FAILED:
                state = phone.detail;
                break;
            default:
                state = getString(R.string.phone_off);
        }
        setText(R.id.field_phone_state, state);
        show(R.id.panel_voice, phone.isInCall());
        if (!phone.isInCall()) {
            digitsSent.setLength(0);
        }
        show(R.id.text_digits, phone.isInCall());
        show(R.id.key_erase, !phone.isInCall());
        setText(R.id.text_digits, digitsSent.toString());
        show(R.id.text_phone_hint, !phone.isInCall());
        setText(R.id.text_voice_source, getString(R.string.voice_source, phone.detail));
        setText(R.id.text_number, isRunning ? phone.detail : number.toString());
        TextView dial = findViewById(R.id.button_dial);
        dial.setText(getString(phone.isDialing() ? R.string.button_cancel_call : isRunning ? R.string.button_end_call : R.string.button_call));
        dial.setBackgroundResource(isRunning ? R.color.band : R.color.done);
        dial.setTextColor(getColor(R.color.text));
        boolean canCall = isRunning || (phone.state == SipPhone.State.REGISTERED || phone.state == SipPhone.State.FAILED) && number.length() > 0;
        dial.setAlpha(canCall ? 1f : 0.45f);
        findViewById(R.id.keypad).setAlpha(isRunning ? 0.45f : 1f);
    }

    /** The level shown follows the robot until the person picks one. */
    private void renderMapPage(LinkStatus status) {
        MapPlan plan = status.plan;
        MapView view = findViewById(R.id.view_map);
        if (plan == null) {
            view.show(null, null, null);
            setText(R.id.text_map_position, getString(R.string.map_no_plan));
            return;
        }
        if (plan != shownPlan) {
            shownPlan = plan;
            fillLevelTabs(plan);
        }
        Pose pose = status.pose;
        String robotLevel = pose.isKnown() && plan.level(pose.level) != null ? pose.level : null;
        String level = mapLevel != null && plan.level(mapLevel) != null ? mapLevel
                : robotLevel != null ? robotLevel : plan.levels.get(0).id;
        view.show(plan, level, pose);
        LinearLayout tabs = findViewById(R.id.map_levels);
        for (int index = 0; index < tabs.getChildCount(); index++) {
            tabs.getChildAt(index).setSelected(plan.levels.get(index).id.equals(level));
        }
        setText(R.id.text_map_position, describePosition(plan, pose, robotLevel, level));
    }

    private String describePosition(MapPlan plan, Pose pose, String robotLevel, String shownLevel) {
        if (robotLevel == null) {
            return getString(R.string.map_unknown);
        }
        if (!robotLevel.equals(shownLevel)) {
            return getString(R.string.map_shown_other, shownLevel, robotLevel);
        }
        MapPlan.Place place = plan.placeAt(robotLevel, pose.x, pose.y);
        return place == null ? getString(R.string.map_between, robotLevel) : getString(R.string.map_here, place.name);
    }

    private void fillLevelTabs(MapPlan plan) {
        LinearLayout tabs = findViewById(R.id.map_levels);
        tabs.removeAllViews();
        for (MapPlan.Level level : plan.levels) {
            TextView tab = new TextView(this, null, 0, R.style.LevelTab);
            tab.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    Math.round(22 * getResources().getDisplayMetrics().density)));
            tab.setText(level.id);
            tab.setOnClickListener(pressed -> {
                RobotSounds.get(this).play(Effect.CLICK);
                mapLevel = level.id;
                if (lastStatus != null) {
                    renderMapPage(lastStatus);
                }
            });
            tabs.addView(tab);
        }
    }

    private void renderAiPage(AiRequestResult result) {
        boolean isNews = result != null && System.currentTimeMillis() - result.at < AI_RESULT_SHOWN_MS;
        show(R.id.text_ai_result, isNews);
        if (!isNews) {
            return;
        }
        switch (result.kind) {
            case SENT:
                setText(R.id.text_ai_result, getString(R.string.ai_sent, result.number));
                break;
            case WAIT:
                setText(R.id.text_ai_result, getString(R.string.ai_wait, result.number));
                break;
            case OFFLINE:
                setText(R.id.text_ai_result, getString(R.string.ai_offline));
                break;
            default:
                setText(R.id.text_ai_result, getString(R.string.ai_none));
        }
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

    /** Orange pin, blinking, while an AI agent holds the robot. Not shown for people, they get the override screen. */
    private void renderAgentPin(ControllerInfo controller) {
        boolean isAgentInControl = controller.active && controller.isAgent;
        show(R.id.indicator_agent, isAgentInControl);
        if (isAgentInControl && !agentBlink.isRunning()) {
            agentBlink.start();
        } else if (!isAgentInControl) {
            agentBlink.cancel();
            findViewById(R.id.indicator_agent).setAlpha(1f);
        }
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
        renderFacts(status);
        int note = status.cameraActive ? R.string.link_watched : R.string.link_secured;
        setText(R.id.text_link_note, getString(status.isParking ? R.string.link_parking : note));
        setText(R.id.text_battery, battery(status));
        show(R.id.button_recognise, !status.isParking);
        renderIdlePages(status);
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

    /** The status page: what the robot is doing, said in a few lines. */
    private void renderFacts(LinkStatus status) {
        setText(R.id.fact_robot, robotState(status));
        setText(R.id.fact_name, orDash(status.deviceName));
        int note = status.cameraActive ? R.string.link_watched : R.string.link_secured;
        setText(R.id.fact_note, getString(status.isParking ? R.string.link_parking : note));
        String place = getString(R.string.map_no_plan);
        if (status.plan != null) {
            Pose pose = status.pose;
            String level = pose.isKnown() && status.plan.level(pose.level) != null ? pose.level : null;
            place = describePosition(status.plan, pose, level, level != null ? level : status.plan.levels.get(0).id);
        }
        setText(R.id.fact_location_value, place);
        String host = status.serverUrl == null ? "" : status.serverUrl.replaceFirst("^[a-z]+://", "");
        setText(R.id.fact_link_value, getString(R.string.link_summary, orDash(host)));
        setText(R.id.fact_control_value, status.controller.isPersonInControl() || status.controller.active
                ? status.controller.userName : getString(R.string.control_nobody));
        setText(R.id.fact_phone_value, phoneSummary(status.phone));
        setText(R.id.fact_sensors_value, getString(status.cameraActive && status.microphoneActive ? R.string.sensors_both
                : status.cameraActive ? R.string.sensors_camera : status.microphoneActive ? R.string.sensors_mic
                : R.string.sensors_idle));
        setText(R.id.fact_sound_value, getString(R.string.sound_summary,
                RobotSounds.get(this).mode().word.toUpperCase(java.util.Locale.ROOT), AppPreferences.get().volumePercent()));
    }

    private String phoneSummary(PhoneStatus phone) {
        switch (phone.state) {
            case REGISTERED:
                return getString(R.string.phone_ready);
            case REGISTERING:
                return getString(R.string.phone_registering);
            case DIALING:
                return getString(R.string.phone_dialing, phone.detail);
            case IN_CALL:
                return getString(R.string.phone_in_call, phone.detail);
            case RINGING:
                return getString(R.string.phone_ringing, phone.detail);
            case FAILED:
                return phone.detail;
            default:
                return getString(R.string.phone_off);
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
