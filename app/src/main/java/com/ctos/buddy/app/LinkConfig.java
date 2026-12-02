package com.ctos.buddy.app;

import android.content.Context;
import com.ctos.buddy.link.ServerKeyOffer;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Which server the robot belongs to and the key it pins. Two sources:
 * <ul>
 * <li>link.json pushed with adb (scripts/deploy.sh) in the external files dir. The key comes from
 * outside the network, and it wins over anything typed on the screen.</li>
 * <li>pairing.json, written when the address was typed on the screen and the fetched key accepted.
 * It lives in the private files dir of the app.</li>
 * </ul>
 * Both hold {"serverUrl", "serverPublicKey", "deviceName"}.
 */
final class LinkConfig {
    private static final String PROVISIONED_FILE = "link.json";
    private static final String PAIRING_FILE = "pairing.json";
    private static final String DEFAULT_DEVICE_NAME = "Buddy";

    final String serverUrl;
    final String serverPublicKey;
    final String deviceName;
    /** True when it was entered on the screen, so it may also be forgotten from the screen. */
    final boolean isPairedOnScreen;

    private LinkConfig(String serverUrl, String serverPublicKey, String deviceName, boolean isPairedOnScreen) {
        this.serverUrl = serverUrl;
        this.serverPublicKey = serverPublicKey;
        this.deviceName = deviceName;
        this.isPairedOnScreen = isPairedOnScreen;
    }

    /**
     * Null when the robot has no server yet.
     *
     * @throws IOException with an actionable message when a file is unreadable or incomplete
     */
    static LinkConfig load(Context context) throws IOException {
        File provisioned = new File(context.getExternalFilesDir(null), PROVISIONED_FILE);
        if (provisioned.exists()) {
            return read(provisioned, false);
        }
        File pairing = pairingFile(context);
        return pairing.exists() ? read(pairing, true) : null;
    }

    static void savePairing(Context context, ServerKeyOffer offer) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("serverUrl", offer.serverUrl);
        json.addProperty("serverPublicKey", offer.publicKey);
        json.addProperty("deviceName", DEFAULT_DEVICE_NAME);
        Files.write(pairingFile(context).toPath(), json.toString().getBytes(StandardCharsets.UTF_8));
    }

    static void forgetPairing(Context context) throws IOException {
        Files.deleteIfExists(pairingFile(context).toPath());
    }

    private static File pairingFile(Context context) {
        return new File(context.getFilesDir(), PAIRING_FILE);
    }

    private static LinkConfig read(File file, boolean isPairedOnScreen) throws IOException {
        try {
            JsonObject json = JsonParser.parseString(
                    new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
            return new LinkConfig(
                    required(json, "serverUrl"),
                    required(json, "serverPublicKey"),
                    json.has("deviceName") ? json.get("deviceName").getAsString() : DEFAULT_DEVICE_NAME,
                    isPairedOnScreen);
        } catch (RuntimeException error) {
            throw new IOException("Invalid " + file.getName() + ": " + error.getMessage(), error);
        }
    }

    private static String required(JsonObject json, String name) {
        if (!json.has(name) || json.get(name).getAsString().trim().isEmpty()) {
            throw new IllegalArgumentException("field \"" + name + "\" is missing");
        }
        return json.get(name).getAsString().trim();
    }
}
