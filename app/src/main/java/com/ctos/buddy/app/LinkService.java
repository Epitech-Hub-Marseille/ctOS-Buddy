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
 * asks it to fetch a server key, to pair with that server and to forget it.
 */
public class LinkService extends Service {
    private static final String CHANNEL_ID = "ctos-link";
    private static final int NOTIFICATION_ID = 1;
    private static final String ACTION_FETCH_KEY = "com.ctos.buddy.FETCH_KEY";
    private static final String ACTION_PAIR = "com.ctos.buddy.PAIR";
    private static final String ACTION_FORGET = "com.ctos.buddy.FORGET";
    private static final String EXTRA_ADDRESS = "address";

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
