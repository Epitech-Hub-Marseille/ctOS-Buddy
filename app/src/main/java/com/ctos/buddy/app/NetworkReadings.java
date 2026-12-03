package com.ctos.buddy.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;
import com.google.gson.JsonObject;

/**
 * How the robot is connected, as telemetry readings for the console. The network name is left out:
 * Android 9 only gives it to apps holding the location permission.
 */
final class NetworkReadings {
    private static final String TAG = "NetworkReadings";
    private static final int FIVE_GHZ_FROM_MHZ = 4_900;

    private final ConnectivityManager connectivity;
    private final WifiManager wifi;

    NetworkReadings(Context context) {
        connectivity = context.getSystemService(ConnectivityManager.class);
        wifi = context.getApplicationContext().getSystemService(WifiManager.class);
    }

    void addTo(JsonObject metrics) {
        try {
            NetworkCapabilities network = connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
            metrics.addProperty("network", typeOf(network));
            if (network != null && network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                addWifi(metrics, wifi.getConnectionInfo());
            }
        } catch (RuntimeException error) {
            // Telemetry must go on without these readings.
            Log.w(TAG, "network state not readable: " + error);
        }
    }

    private static String typeOf(NetworkCapabilities network) {
        if (network == null) {
            return "none";
        }
        if (network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return "wifi";
        }
        return network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "ethernet" : "other";
    }

    private static void addWifi(JsonObject metrics, WifiInfo connection) {
        metrics.addProperty("wifiSignalDbm", connection.getRssi());
        metrics.addProperty("wifiLinkMbps", connection.getLinkSpeed());
        metrics.addProperty("wifiBandGhz", connection.getFrequency() >= FIVE_GHZ_FROM_MHZ ? "5" : "2.4");
    }
}
