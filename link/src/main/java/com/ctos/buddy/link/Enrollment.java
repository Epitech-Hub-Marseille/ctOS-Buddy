package com.ctos.buddy.link;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.security.GeneralSecurityException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Enrollment by public key against the ctOS REST API (POST /api/v1/enroll, GET /api/v1/enroll/{id}).
 * The admin compares the fingerprint shown on the robot screen with the one in the console and approves.
 */
public final class Enrollment {
    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_ACTIVE = "active";

    private static final MediaType JSON = MediaType.get("application/json");

    /** Everything of the ctOS server lives under /api. */
    private static final String DEVICE_SOCKET_PATH = "/api/ws/device";

    private static final long MAX_KEY_ANSWER_BYTES = 4 * 1024;

    private final OkHttpClient client = new OkHttpClient();
    private final String baseUrl;

    /** @param baseUrl server root without a trailing slash, for example https://ctos.example.org */
    public Enrollment(String baseUrl) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    /**
     * Asks the server for its public key. The answer is only as trustworthy as the connection it came
     * over, so it is shown to the installer before being pinned. Redirects are not followed: the key
     * must come from the address that was typed.
     */
    public ServerKeyOffer fetchServerKey() throws IOException {
        OkHttpClient direct = client.newBuilder().followRedirects(false).followSslRedirects(false).build();
        Request request = new Request.Builder().url(baseUrl + "/api/v1/server-key").build();
        try (Response response = direct.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("the server answered HTTP " + response.code());
            }
            String text = response.peekBody(MAX_KEY_ANSWER_BYTES).string();
            String publicKey = JsonParser.parseString(text).getAsJsonObject().get("publicKey").getAsString();
            String fingerprint = LinkKeys.fingerprint(LinkKeys.decodePublicKey(publicKey));
            return new ServerKeyOffer(baseUrl, publicKey, LinkKeys.formatFingerprint(fingerprint));
        } catch (GeneralSecurityException | RuntimeException error) {
            throw new IOException("this is not the answer of a ctOS server", error);
        }
    }

    /** Registers the public key and returns the device id assigned by the server. */
    public String request(String publicKeyBase64, String model, String name) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("publicKey", publicKeyBase64);
        body.addProperty("model", model);
        body.addProperty("name", name);
        Request request = new Request.Builder()
                .url(baseUrl + "/api/v1/enroll")
                .post(RequestBody.create(body.toString(), JSON))
                .build();
        try (Response response = client.newCall(request).execute()) {
            String text = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                throw new IOException("Enrollment refused: HTTP " + response.code() + " " + text);
            }
            return JsonParser.parseString(text).getAsJsonObject().get("deviceId").getAsString();
        }
    }

    /** Returns the enrollment status: pending, active, or a final refusal such as revoked. */
    public String status(String deviceId) throws IOException {
        Request request = new Request.Builder().url(baseUrl + "/api/v1/enroll/" + deviceId).build();
        try (Response response = client.newCall(request).execute()) {
            String text = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                throw new IOException("Enrollment status failed: HTTP " + response.code());
            }
            return JsonParser.parseString(text).getAsJsonObject().get("status").getAsString();
        }
    }

    /** ws(s) address of the device channel for a server root. https becomes wss, http becomes ws. */
    public static String deviceSocketUrl(String baseUrl) {
        String root = baseUrl.replaceAll("/+$", "");
        if (root.startsWith("https://")) {
            return "wss://" + root.substring("https://".length()) + DEVICE_SOCKET_PATH;
        }
        if (root.startsWith("http://")) {
            return "ws://" + root.substring("http://".length()) + DEVICE_SOCKET_PATH;
        }
        throw new IllegalArgumentException("serverUrl must start with http:// or https://, got: " + root);
    }
}
