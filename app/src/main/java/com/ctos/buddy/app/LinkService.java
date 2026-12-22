package com.ctos.buddy.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;
import com.ctos.buddy.R;
import com.ctos.buddy.link.Enrollment;
import com.ctos.buddy.link.ServerAddress;
import com.ctos.buddy.link.ServerKeyOffer;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Background service that keeps the robot connected to the ctOS server. It lives apart from the
 * activity so a paused app (Companion can interrupt it) does not drop the connection. The screen
 * asks it to fetch a server key, to pair with that server and to forget it, and passes on the
 * answers to the consent question and the hang-up button.
 */
public class LinkService extends Service {
    private static final String CHANNEL_ID = "ctos-link";
    private static final int NOTIFICATION_ID = 1;
    private static final String ACTION_FETCH_KEY = "com.ctos.buddy.FETCH_KEY";
    private static final String ACTION_PAIR = "com.ctos.buddy.PAIR";
    private static final String ACTION_FORGET = "com.ctos.buddy.FORGET";
    private static final String ACTION_ACCEPT = "com.ctos.buddy.ACCEPT_ENROLMENT";
    private static final String ACTION_DECLINE = "com.ctos.buddy.DECLINE_ENROLMENT";
    private static final String ACTION_DISMISS = "com.ctos.buddy.DISMISS_ENROLMENT";
    private static final String ACTION_HANG_UP = "com.ctos.buddy.HANG_UP";
    private static final String ACTION_START_RECOGNITION = "com.ctos.buddy.START_RECOGNITION";
    private static final String ACTION_STOP_RECOGNITION = "com.ctos.buddy.STOP_RECOGNITION";
    private static final String ACTION_FOLLOW = "com.ctos.buddy.FOLLOW";
    private static final String ACTION_DIAL = "com.ctos.buddy.DIAL";
    private static final String ACTION_REQUEST_AI = "com.ctos.buddy.REQUEST_AI";
    private static final String ACTION_VERIFY_CODE = "com.ctos.buddy.VERIFY_CODE";
    private static final String EXTRA_NUMBER = "number";
    private static final String EXTRA_CODE = "code";
    private static final String ACTION_SEND_DIGIT = "com.ctos.buddy.SEND_DIGIT";
    private static final String EXTRA_DIGIT = "digit";
    private static final String EXTRA_ADDRESS = "address";
    private static final String EXTRA_PERSON = "person";

    private final LinkStatusStore status = LinkStatusStore.get();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler mainThread = new Handler(Looper.getMainLooper());
    // The fields below are only touched on the main thread.
    private LinkSession session;
    private ServerKeyOffer offer;
    private String requestedAddress = "";

    /** Asks for the key of the server at an address as typed by a person. */
    static Intent fetchKey(Context context, String address) {
        return new Intent(context, LinkService.class).setAction(ACTION_FETCH_KEY).putExtra(EXTRA_ADDRESS, address);
    }

    /** Pins the key fetched for this server and connects. */
    static Intent pair(Context context, String serverUrl) {
        return new Intent(context, LinkService.class).setAction(ACTION_PAIR).putExtra(EXTRA_ADDRESS, serverUrl);
    }

    /** Drops a server that was paired on the screen. */
    static Intent forget(Context context) {
        return new Intent(context, LinkService.class).setAction(ACTION_FORGET);
    }

    /** The person at the robot answered the consent question about this id. */
    static Intent answerEnrolment(Context context, String personId, boolean isAccepted) {
        return new Intent(context, LinkService.class)
                .setAction(isAccepted ? ACTION_ACCEPT : ACTION_DECLINE).putExtra(EXTRA_PERSON, personId);
    }

    static Intent dismissEnrolment(Context context) {
        return new Intent(context, LinkService.class).setAction(ACTION_DISMISS);
    }

    /** The person at the robot dials a number of the PBX on the keypad. */
    static Intent dial(Context context, String number) {
        return new Intent(context, LinkService.class).setAction(ACTION_DIAL).putExtra(EXTRA_NUMBER, number);
    }

    /** A maintenance code typed on the keypad of the preferences. Only passed on, never logged. */
    static Intent verifyCode(Context context, String code) {
        return new Intent(context, LinkService.class).setAction(ACTION_VERIFY_CODE).putExtra(EXTRA_CODE, code);
    }

    /** The person at the robot pressed the wake-up button: they want an AI to come and talk to them. */
    /** A key pressed during a call, for the menu of an answering machine. */
    static Intent sendDigit(Context context, char digit) {
        return new Intent(context, LinkService.class).setAction(ACTION_SEND_DIGIT).putExtra(EXTRA_DIGIT, digit);
    }

    static Intent requestAi(Context context) {
        return new Intent(context, LinkService.class).setAction(ACTION_REQUEST_AI);
    }

    static Intent hangUp(Context context) {
        return new Intent(context, LinkService.class).setAction(ACTION_HANG_UP);
    }

    /** The person at the robot opens or closes the recognition view. */
    static Intent recognition(Context context, boolean isOn) {
        return new Intent(context, LinkService.class).setAction(isOn ? ACTION_START_RECOGNITION : ACTION_STOP_RECOGNITION);
    }

    /** The person at the robot pressed Follow under a name in the recognition view. */
    static Intent follow(Context context, String personId) {
        return new Intent(context, LinkService.class).setAction(ACTION_FOLLOW).putExtra(EXTRA_PERSON, personId);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION_ID, buildNotification());
        if (session == null) {
            restartSession();
        }
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_FETCH_KEY.equals(action)) {
            fetchServerKey(intent.getStringExtra(EXTRA_ADDRESS));
        } else if (ACTION_PAIR.equals(action)) {
            pairWith(intent.getStringExtra(EXTRA_ADDRESS));
        } else if (ACTION_FORGET.equals(action)) {
            forgetServer();
        } else if (ACTION_ACCEPT.equals(action)) {
            session.acceptEnrolment(intent.getStringExtra(EXTRA_PERSON));
        } else if (ACTION_DECLINE.equals(action)) {
            session.declineEnrolment(intent.getStringExtra(EXTRA_PERSON));
        } else if (ACTION_DISMISS.equals(action)) {
            session.dismissEnrolmentResult();
        } else if (ACTION_DIAL.equals(action)) {
            session.dial(intent.getStringExtra(EXTRA_NUMBER));
        } else if (ACTION_SEND_DIGIT.equals(action)) {
            session.sendDigit(intent.getCharExtra(EXTRA_DIGIT, ' '));
        } else if (ACTION_VERIFY_CODE.equals(action)) {
            session.verifyMaintenanceCode(intent.getStringExtra(EXTRA_CODE));
        } else if (ACTION_REQUEST_AI.equals(action)) {
            session.requestAi();
        } else if (ACTION_HANG_UP.equals(action)) {
            session.hangUp();
        } else if (ACTION_START_RECOGNITION.equals(action)) {
            session.startRecognitionOnRobot();
        } else if (ACTION_FOLLOW.equals(action)) {
            followOnRobot(intent.getStringExtra(EXTRA_PERSON));
        } else if (ACTION_STOP_RECOGNITION.equals(action)) {
            session.stopRecognitionOnRobot();
        }
        return START_STICKY; // the system restarts the service if it is killed
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (session != null) {
            session.close();
        }
        network.shutdownNow();
        super.onDestroy();
    }

    private void followOnRobot(String personId) {
        String refusal = session.followOnRobot(personId);
        if (refusal != null) {
            Toast.makeText(this, refusal, Toast.LENGTH_LONG).show();
        }
    }

    private void restartSession() {
        if (session != null) {
            session.close();
            status.reset();
        }
        offer = null;
        requestedAddress = "";
        session = new LinkSession(this);
        session.start();
    }

    private void fetchServerKey(String typedAddress) {
        if (!status.current().isPairingAllowed) {
            return;
        }
        offer = null;
        String serverUrl;
        try {
            serverUrl = ServerAddress.normalize(typedAddress);
        } catch (IllegalArgumentException error) {
            status.setOffer("", "", error.getMessage());
            return;
        }
        requestedAddress = serverUrl;
        status.setOffer("", "", getString(R.string.pairing_fetching, serverUrl));
        network.execute(() -> {
            try {
                ServerKeyOffer fetched = new Enrollment(serverUrl).fetchServerKey();
                mainThread.post(() -> showOffer(fetched));
            } catch (IOException error) {
                mainThread.post(() -> showFetchFailure(serverUrl, error.getMessage()));
            }
        });
    }

    private void showOffer(ServerKeyOffer fetched) {
        if (!fetched.serverUrl.equals(requestedAddress)) {
            return; // an answer for an address that was replaced in the meantime
        }
        offer = fetched;
        boolean isEncrypted = fetched.serverUrl.startsWith("https://");
        String advice = getString(isEncrypted ? R.string.pairing_compare : R.string.pairing_compare_unencrypted);
        status.setOffer(fetched.serverUrl, fetched.fingerprint, advice);
    }

    private void showFetchFailure(String serverUrl, String cause) {
        if (serverUrl.equals(requestedAddress)) {
            status.setOffer("", "", getString(R.string.pairing_failed, serverUrl, cause));
        }
    }

    private void pairWith(String serverUrl) {
        if (offer == null || !offer.serverUrl.equals(serverUrl)) {
            return;
        }
        try {
            LinkConfig.savePairing(this, offer);
            restartSession();
        } catch (IOException error) {
            status.setOffer("", "", "Cannot save the pairing: " + error.getMessage());
        }
    }

    /** Refused while online: a passer-by must not be able to detach a robot that is in service. */
    private void forgetServer() {
        LinkStatus current = status.current();
        if (!current.canChangeServer || current.phase == LinkStatus.Phase.ONLINE) {
            return;
        }
        try {
            LinkConfig.forgetPairing(this);
            PeopleFeature.forgetEveryone(this);
            restartSession();
        } catch (IOException error) {
            status.setPhase(LinkStatus.Phase.SETUP_REQUIRED, "Cannot forget the server: " + error.getMessage());
        }
    }

    private Notification buildNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(
                new NotificationChannel(CHANNEL_ID, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_text))
                .setSmallIcon(R.drawable.ic_launcher)
                .setOngoing(true)
                .build();
    }
}
