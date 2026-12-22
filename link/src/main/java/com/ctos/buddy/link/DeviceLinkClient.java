package com.ctos.buddy.link;

import com.google.gson.JsonObject;
import com.ctos.buddy.link.people.EnrolmentRequest;
import com.ctos.buddy.link.people.FaceBox;
import com.ctos.buddy.link.people.FaceObservation;
import com.ctos.buddy.link.people.Person;
import com.ctos.buddy.link.people.Enrolments;
import com.ctos.buddy.link.people.ProfileCard;
import com.ctos.buddy.link.people.Sighting;
import com.ctos.buddy.link.nav.MapPlan;
import com.ctos.buddy.link.phone.PhoneAccount;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * Device side of the encrypted link: handshake, encrypted frames and reconnect with exponential
 * backoff and jitter. Port of DeviceLinkClient in ctos-api-contract/src/link/client.ts.
 */
public final class DeviceLinkClient implements VideoSender.Link {
    private static final double JITTER_RATIO = 0.3;
    private static final int NORMAL_CLOSE = 1000;
    private static final int MAX_ENROLMENT_MESSAGE_CHARS = 200;

    private final String url;
    private final String deviceId;
    private final PrivateKey identityKey;
    private final PublicKey serverPublicKey;
    private final CommandHandler commandHandler;
    private final LinkListener listener;
    private final OkHttpClient httpClient = new OkHttpClient.Builder()
            .pingInterval(0, TimeUnit.SECONDS) // the server pings, OkHttp answers pongs on its own
            .build();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    /** One worker keeps direct commands (a 10 Hz drive stream) in the order they arrived. */
    private final ExecutorService commandWorker = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private final ScreenImageAssembler screenImage = new ScreenImageAssembler();
    private final ClipAssembler soundClip = new ClipAssembler();
    private final ClipAssembler announcement = new ClipAssembler();
    private final Object sendLock = new Object();
    private volatile boolean isServerRecognising;

    private WebSocket socket;
    private volatile DeviceHandshake handshake;
    private SecureChannel channel;
    private long sendSeq;
    private long retryDelayMs = LinkConstants.BACKOFF_MIN_MS;
    private volatile boolean stopped = true;

    public DeviceLinkClient(String url, String deviceId, PrivateKey identityKey, PublicKey serverPublicKey,
                            CommandHandler commandHandler, LinkListener listener) {
        this.url = url;
        this.deviceId = deviceId;
        this.identityKey = identityKey;
        this.serverPublicKey = serverPublicKey;
        this.commandHandler = commandHandler;
        this.listener = listener;
    }

    public void start() {
        stopped = false;
        scheduler.execute(this::connect);
    }

    public void stop() {
        stopped = true;
        synchronized (sendLock) {
            if (socket != null) {
                socket.close(NORMAL_CLOSE, "device stopping");
            }
        }
        scheduler.shutdownNow();
        commandWorker.shutdownNow();
    }

    public boolean isReady() {
        synchronized (sendLock) {
            return channel != null && socket != null;
        }
    }

    /** Returns false when the link is not ready. Telemetry is not queued, a newer sample replaces it. */
    public boolean sendTelemetry(int batteryPercent, JsonObject metrics) {
        JsonObject payload = new JsonObject();
        payload.addProperty("batteryPercent", batteryPercent);
        payload.add("metrics", metrics);
        return send("telemetry", payload);
    }

    /** Bytes accepted for sending that have not left the robot yet. */
    @Override
    public long queuedBytes() {
        synchronized (sendLock) {
            return socket != null ? socket.queueSize() : 0;
        }
    }

    /** Part of an H.264 picture. Use VideoSender, which splits pictures and decides what to drop. */
    @Override
    public boolean sendVideoPart(String base64, boolean isKey, boolean isEnd) {
        JsonObject payload = new JsonObject();
        payload.addProperty("data", base64);
        payload.addProperty("key", isKey);
        payload.addProperty("end", isEnd);
        return send("video.frame", payload);
    }

    /** A piece of what the microphone hears. Dropped when empty, or when the link is behind, like video. */
    public boolean sendAudio(byte[] pcm) {
        // The server refuses an empty piece and closes the link over it.
        if (pcm.length == 0 || queuedBytes() > LinkConstants.VIDEO_MAX_QUEUED_BYTES) {
            return false;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("data", Base64.getEncoder().encodeToString(pcm));
        return send("audio.frame", payload);
    }

    /** A camera picture for the server to recognise, in as many parts as it needs. */
    public boolean sendFacePicture(int ref, String personId, byte[] jpeg, boolean isFromVideo) {
        String data = Base64.getEncoder().encodeToString(jpeg);
        for (int from = 0; from < data.length(); from += LinkConstants.FACE_PART_CHARS) {
            int to = Math.min(data.length(), from + LinkConstants.FACE_PART_CHARS);
            JsonObject payload = new JsonObject();
            payload.addProperty("ref", ref);
            if (personId != null) {
                payload.addProperty("personId", personId);
            }
            payload.addProperty("data", data.substring(from, to));
            payload.addProperty("end", to == data.length());
            if (isFromVideo) {
                payload.addProperty("fromVideo", true);
            }
            if (!send("face.picture", payload)) {
                return false;
            }
        }
        return true;
    }

    /** Answers people.enrol. photo and message may be null. */
    public boolean sendEnrolment(String personId, String outcome, String photo, String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("personId", personId);
        payload.addProperty("outcome", outcome);
        if (Enrolments.ACCEPTED.equals(outcome)) {
            // The consent text of this app covers the profile card.
            payload.addProperty("showsCard", true);
            // It also says that fixed cameras recognise the person.
            payload.addProperty("coversCameras", true);
        }
        if (photo != null) {
            payload.addProperty("photo", photo);
        }
        if (message != null) {
            payload.addProperty("message", shorten(message));
        }
        return send("people.enrolment", payload);
    }

    private static String shorten(String message) {
        return message.length() > MAX_ENROLMENT_MESSAGE_CHARS ? message.substring(0, MAX_ENROLMENT_MESSAGE_CHARS) : message;
    }

    private boolean send(String type, JsonObject payload) {
        synchronized (sendLock) {
            if (channel == null || socket == null) {
                return false;
            }
            try {
                byte[] plain = LinkMessages.envelope(type, ++sendSeq, payload).toString().getBytes(StandardCharsets.UTF_8);
                if (plain.length > LinkConstants.MAX_FRAME_BYTES) {
                    --sendSeq;
                    return false;
                }
                return socket.send(ByteString.of(channel.encrypt(plain)));
            } catch (HandshakeException error) {
                socket.close(LinkConstants.CLOSE_PROTOCOL_ERROR, "encrypt failed");
                return false;
            }
        }
    }

    private void connect() {
        if (stopped) {
            return;
        }
        listener.onStateChange(LinkListener.State.CONNECTING, null);
        try {
            handshake = new DeviceHandshake(deviceId, identityKey, serverPublicKey);
        } catch (GeneralSecurityException error) {
            listener.onStateChange(LinkListener.State.CLOSED, "Cannot start handshake: " + error.getMessage());
            scheduleReconnect();
            return;
        }
        synchronized (sendLock) {
            channel = null;
            sendSeq = 0;
            socket = httpClient.newWebSocket(new Request.Builder().url(url).build(), new SocketEvents());
        }
    }

    private void scheduleReconnect() {
        if (stopped) {
            return;
        }
        long jitter = (long) (random.nextDouble() * retryDelayMs * JITTER_RATIO);
        scheduler.schedule(this::connect, retryDelayMs + jitter, TimeUnit.MILLISECONDS);
        retryDelayMs = Math.min(retryDelayMs * 2, LinkConstants.BACKOFF_MAX_MS);
    }

    private final class SocketEvents extends WebSocketListener {
        @Override
        public void onOpen(WebSocket webSocket, Response response) {
            webSocket.send(handshake.hello().toString());
        }

        @Override
        public void onMessage(WebSocket webSocket, String text) {
            if (channel != null) {
                fail(webSocket, "Text frame after handshake");
                return;
            }
            try {
                DeviceHandshake.Completed completed = handshake.onChallenge(com.google.gson.JsonParser.parseString(text).getAsJsonObject());
                synchronized (sendLock) {
                    channel = completed.channel;
                }
                webSocket.send(completed.auth.toString());
            } catch (HandshakeException | RuntimeException error) {
                fail(webSocket, "Handshake failed: " + error.getMessage());
            }
        }

        @Override
        public void onMessage(WebSocket webSocket, ByteString bytes) {
            if (channel == null) {
                fail(webSocket, "Binary frame before handshake");
                return;
            }
            try {
                handleFrame(LinkMessages.parseServerFrame(channel.decrypt(bytes.toByteArray())));
            } catch (HandshakeException error) {
                fail(webSocket, error.getMessage());
            }
        }

        /** Answers the server's goodbye. Without this the socket stays open and keeps sending into it. */
        @Override
        public void onClosing(WebSocket webSocket, int code, String reason) {
            webSocket.close(NORMAL_CLOSE, null);
        }

        @Override
        public void onClosed(WebSocket webSocket, int code, String reason) {
            handleClose(webSocket, code, "closed with code " + code);
        }

        @Override
        public void onFailure(WebSocket webSocket, Throwable error, Response response) {
            handleClose(webSocket, 0, "connection failed: " + (error instanceof IOException ? error.getMessage() : error));
        }
    }

    private void fail(WebSocket webSocket, String detail) {
        listener.onStateChange(LinkListener.State.CLOSED, detail);
        webSocket.close(LinkConstants.CLOSE_PROTOCOL_ERROR, "protocol error");
    }

    private void handleClose(WebSocket closedSocket, int code, String detail) {
        synchronized (sendLock) {
            if (socket != closedSocket) {
                return; // a late event from a socket that was already replaced
            }
            channel = null;
            socket = null;
        }
        screenImage.reset();
        soundClip.reset();
        announcement.reset();
        listener.onAudioStop();
        listener.onController(ControllerInfo.none());
        listener.onVideoStop();
        listener.onPhoneAccount(null); // the server sends it again after reconnecting
        isServerRecognising = false;
        listener.onServerRecognition(false);
        listener.onStateChange(LinkListener.State.CLOSED, detail);
        // Revoked means the admin removed the device on purpose, retrying would only add noise.
        if (code == LinkConstants.CLOSE_REVOKED) {
            stopped = true;
            listener.onRevoked();
            return;
        }
        scheduleReconnect();
    }

    private void handleFrame(LinkMessages.ServerFrame frame) {
        switch (frame.type) {
            case "session.ready":
                retryDelayMs = LinkConstants.BACKOFF_MIN_MS;
                listener.onStateChange(LinkListener.State.READY, null);
                send("capabilities.report", capabilityReport());
                break;
            case "command":
                runCommand(frame.payload);
                break;
            case "session.controller":
                listener.onController(parseController(frame.payload));
                break;
            case "screen.image":
                receiveScreenImage(frame.payload);
                break;
            case "screen.clear":
                screenImage.reset();
                listener.onScreenImage(null);
                break;
            case "audio.talk":
                receiveSpeech(frame.payload);
                break;
            case "audio.clip":
                receiveSoundClip(frame.payload);
                break;
            case "audio.announce":
                receiveAnnouncement(frame.payload);
                break;
            case "audio.stop":
                soundClip.reset();
                listener.onAudioStop();
                break;
            case "phone.configure":
                receivePhoneAccount(frame.payload);
                break;
            case "map.plan":
                listener.onMapPlan(MapPlan.parse(frame.payload));
                break;
            case "ai.requested":
                receiveAiAnswer(frame.payload);
                break;
            case "maintenance.checked":
                receiveMaintenanceAnswer(frame.payload);
                break;
            case "emergency.state":
                listener.onEmergency(frame.payload.has("kind") ? frame.payload.get("kind").getAsString() : "none");
                break;
            case "emergency.notice":
                listener.onEmergencyNotice(frame.payload.has("kind") ? frame.payload.get("kind").getAsString() : "ai-shutdown");
                break;
            case "people.enrol":
                receiveEnrolmentRequest(frame.payload);
                break;
            case "people.sync":
                receivePeople(frame.payload);
                break;
            case "people.card":
                receiveCard(frame.payload);
                break;
            case "face.seen":
                receiveFaces(frame.payload);
                break;
            case "video.start":
                listener.onVideoStart(parseFrameRate(frame.payload));
                break;
            case "video.stop":
                listener.onVideoStop();
                break;
            default:
                break; // unknown types are ignored on purpose, see LinkMessages
        }
    }

    private JsonObject capabilityReport() {
        JsonObject report = new JsonObject();
        report.addProperty("protocol", ActionDefinitions.PROTOCOL);
        report.addProperty("model", ActionDefinitions.MODEL);
        report.add("actions", ActionDefinitions.buddyActions());
        report.add("video", videoSpec());
        report.add("screen", screenSpec());
        report.add("audio", audioSpec());
        report.add("people", peopleSpec());
        report.add("phone", phoneSpec());
        return report;
    }

    private static JsonObject peopleSpec() {
        JsonObject people = new JsonObject();
        people.addProperty("maxPeople", LinkConstants.MAX_PEOPLE);
        return people;
    }

    private static JsonObject phoneSpec() {
        JsonObject phone = new JsonObject();
        phone.addProperty("transport", "udp");
        return phone;
    }

    /** The wake-up button: somebody at the robot wants an AI. Answered with ai.requested. */
    public boolean requestAi() {
        return send("ai.request", new JsonObject());
    }

    /** A person typed a maintenance code. Answered with maintenance.checked, the code is never kept. */
    public boolean verifyMaintenanceCode(String code) {
        JsonObject payload = new JsonObject();
        payload.addProperty("code", code);
        return send("maintenance.verify", payload);
    }

    private void receiveMaintenanceAnswer(JsonObject payload) {
        boolean isOk = payload.has("ok") && payload.get("ok").isJsonPrimitive() && payload.get("ok").getAsBoolean();
        String name = payload.has("name") && payload.get("name").isJsonPrimitive() ? payload.get("name").getAsString() : "";
        listener.onMaintenanceChecked(isOk, name, intOf(payload, "waitSeconds"));
    }

    private void receiveAiAnswer(JsonObject payload) {
        JsonElement status = payload.get("status");
        if (status == null || !status.isJsonPrimitive()) {
            return;
        }
        listener.onAiRequested(status.getAsString(), intOf(payload, "listeners"), intOf(payload, "waitSeconds"));
    }

    private static int intOf(JsonObject payload, String name) {
        try {
            return payload.has(name) ? payload.get(name).getAsInt() : 0;
        } catch (RuntimeException unreadable) {
            return 0;
        }
    }

    private void receivePhoneAccount(JsonObject payload) {
        JsonElement account = payload.get("account");
        if (account == null || account.isJsonNull()) {
            listener.onPhoneAccount(null);
            return;
        }
        try {
            JsonObject fields = account.getAsJsonObject();
            listener.onPhoneAccount(new PhoneAccount(fields.get("server").getAsString(), fields.get("port").getAsInt(),
                    fields.get("username").getAsString(), fields.get("password").getAsString(),
                    fields.get("answerAfterSeconds").getAsInt()));
        } catch (IllegalStateException | NullPointerException | NumberFormatException error) {
            listener.onCommandError("phone", "Unreadable phone account");
        }
    }

    private void receiveEnrolmentRequest(JsonObject payload) {
        try {
            listener.onEnrolmentRequest(new EnrolmentRequest(payload.get("personId").getAsString(),
                    payload.get("name").getAsString(), payload.get("role").getAsString(),
                    payload.get("requestedBy").getAsString(), isServerRecognising));
        } catch (IllegalStateException | NullPointerException error) {
            listener.onCommandError("enrolment", "Unreadable enrolment request");
        }
    }

    /** A damaged list is ignored as a whole: acting on half of it would forget faces by mistake. */
    private void receivePeople(JsonObject payload) {
        try {
            JsonArray entries = payload.getAsJsonArray("people");
            List<Person> people = new ArrayList<>();
            for (JsonElement entry : entries) {
                JsonObject fields = entry.getAsJsonObject();
                people.add(new Person(fields.get("personId").getAsString(), fields.get("name").getAsString(),
                        fields.get("role").getAsString(), Instant.parse(fields.get("expiresAt").getAsString()).toEpochMilli()));
            }
            JsonElement recognises = payload.get("recognises");
            isServerRecognising = recognises != null && recognises.getAsBoolean();
            listener.onServerRecognition(isServerRecognising);
            listener.onPeople(people);
        } catch (ClassCastException | IllegalStateException | NullPointerException | DateTimeParseException error) {
            listener.onCommandError("people", "Unreadable list of people");
        }
    }

    private void receiveCard(JsonObject payload) {
        try {
            JsonElement title = payload.get("title");
            JsonElement photo = payload.get("photo");
            ProfileCard card = new ProfileCard(title != null ? title.getAsString() : null,
                    parseTexts(payload.getAsJsonArray("departments")), parseClearances(payload.getAsJsonArray("clearances")),
                    photo != null ? photo.getAsString() : null);
            listener.onPersonCard(payload.get("personId").getAsString(), card);
        } catch (ClassCastException | IllegalStateException | NullPointerException error) {
            listener.onCommandError("people", "Unreadable profile card");
        }
    }

    private static List<ProfileCard.Clearance> parseClearances(JsonArray entries) {
        List<ProfileCard.Clearance> clearances = new ArrayList<>();
        for (JsonElement entry : entries) {
            JsonObject fields = entry.getAsJsonObject();
            JsonElement site = fields.get("site");
            clearances.add(new ProfileCard.Clearance(fields.get("code").getAsString(), fields.get("name").getAsString(),
                    fields.get("color").getAsString(), site != null ? site.getAsString() : null));
        }
        return clearances;
    }

    private static List<String> parseTexts(JsonArray entries) {
        List<String> texts = new ArrayList<>();
        for (JsonElement entry : entries) {
            texts.add(entry.getAsString());
        }
        return texts;
    }

    /** An unreadable answer counts as a failed look, the robot then recognises by itself. */
    private void receiveFaces(JsonObject payload) {
        int ref = -1;
        try {
            ref = payload.get("ref").getAsInt();
            List<FaceObservation> faces = new ArrayList<>();
            for (JsonElement entry : payload.getAsJsonArray("faces")) {
                faces.add(parseFace(entry.getAsJsonObject()));
            }
            JsonElement failed = payload.get("failed");
            listener.onFacesSeen(ref, failed != null && failed.getAsBoolean(), faces);
        } catch (ClassCastException | IllegalStateException | NullPointerException | NumberFormatException
                | IndexOutOfBoundsException error) {
            listener.onFacesSeen(ref, true, new ArrayList<>());
            listener.onCommandError("recognition", "Unreadable answer from the server");
        }
    }

    private static FaceObservation parseFace(JsonObject face) {
        JsonArray box = face.getAsJsonArray("box");
        JsonElement personId = face.get("personId");
        Sighting sighting = new Sighting(personId != null ? personId.getAsString() : "", face.get("similarity").getAsDouble());
        return new FaceObservation(new FaceBox(box.get(0).getAsFloat(), box.get(1).getAsFloat(),
                box.get(2).getAsFloat(), box.get(3).getAsFloat()), sighting);
    }

    private static JsonObject screenSpec() {
        JsonObject screen = new JsonObject();
        screen.addProperty("maxImageBytes", LinkConstants.SCREEN_IMAGE_MAX_BYTES);
        screen.addProperty("maxAnimationBytes", LinkConstants.SCREEN_ANIMATION_MAX_BYTES);
        return screen;
    }

    private void receiveScreenImage(JsonObject payload) {
        try {
            byte[] picture = screenImage.add(payload.get("data").getAsString(), payload.get("end").getAsBoolean());
            if (picture != null) {
                listener.onScreenImage(picture);
            }
        } catch (IllegalArgumentException error) {
            listener.onCommandError("screen image", error.getMessage());
        }
    }

    private static JsonObject audioSpec() {
        JsonObject audio = new JsonObject();
        audio.addProperty("sampleRate", LinkConstants.AUDIO_SAMPLE_RATE);
        audio.addProperty("maxClipSeconds", LinkConstants.AUDIO_MAX_CLIP_SECONDS);
        audio.addProperty("announcements", true);
        return audio;
    }

    private void receiveSpeech(JsonObject payload) {
        try {
            listener.onSpeech(Base64.getDecoder().decode(payload.get("data").getAsString()));
        } catch (IllegalArgumentException error) {
            listener.onCommandError("speech", "Speech is not base64");
        }
    }

    private void receiveSoundClip(JsonObject payload) {
        try {
            byte[] clip = soundClip.add(payload.get("data").getAsString(), payload.get("end").getAsBoolean());
            if (clip != null) {
                listener.onSoundClip(clip);
            }
        } catch (IllegalArgumentException error) {
            listener.onCommandError("sound", error.getMessage());
        }
    }

    private void receiveAnnouncement(JsonObject payload) {
        try {
            byte[] sound = announcement.add(payload.get("data").getAsString(), payload.get("end").getAsBoolean());
            if (sound != null) {
                listener.onAnnouncement(sound);
            }
        } catch (IllegalArgumentException error) {
            listener.onCommandError("announcement", error.getMessage());
        }
    }

    private static JsonObject videoSpec() {
        JsonObject video = new JsonObject();
        video.addProperty("codec", "h264");
        video.addProperty("width", LinkConstants.VIDEO_WIDTH);
        video.addProperty("height", LinkConstants.VIDEO_HEIGHT);
        video.addProperty("maxFps", LinkConstants.VIDEO_MAX_FPS);
        return video;
    }

    /** The rate the server asked for, kept within what the capability report announced. */
    static int parseFrameRate(JsonObject payload) {
        int requested = payload.has("fps") ? payload.get("fps").getAsInt() : LinkConstants.VIDEO_MAX_FPS;
        return Math.max(1, Math.min(LinkConstants.VIDEO_MAX_FPS, requested));
    }

    private static ControllerInfo parseController(JsonObject payload) {
        boolean active = payload.has("active") && payload.get("active").getAsBoolean();
        String userName = payload.has("userName") ? payload.get("userName").getAsString() : "";
        String role = payload.has("role") ? payload.get("role").getAsString() : "";
        boolean isAgent = payload.has("isAgent") && payload.get("isAgent").getAsBoolean();
        return new ControllerInfo(active, userName, role, isAgent);
    }

    private void runCommand(JsonObject payload) {
        CommandRequest command = new CommandRequest(
                payload.get("commandId").getAsString(),
                payload.get("action").getAsString(),
                payload.has("params") ? payload.getAsJsonObject("params") : new JsonObject(),
                payload.has("direct") && payload.get("direct").getAsBoolean());
        listener.onCommandReceived(command.action, command.direct);
        commandWorker.execute(() -> execute(command));
    }

    private void execute(CommandRequest command) {
        if (command.direct) {
            try {
                commandHandler.onCommand(command, new IgnoredCompletion());
            } catch (Exception error) {
                // Direct control has no result channel, so the UI log is the only place to report it.
                listener.onCommandError(command.action, describe(error));
            }
            return;
        }
        sendResult(command.commandId, "running", null);
        OnceCompletion completion = new OnceCompletion(command);
        try {
            commandHandler.onCommand(command, completion);
        } catch (Exception error) {
            completion.fail(describe(error));
        }
    }

    private static String describe(Exception error) {
        return error.getMessage() != null ? error.getMessage() : "Command failed";
    }

    /** The robot may report both a success and a late error, only the first outcome is sent. */
    private final class OnceCompletion implements CommandHandler.Completion {
        private final CommandRequest command;
        private final AtomicBoolean finished = new AtomicBoolean(false);

        OnceCompletion(CommandRequest command) {
            this.command = command;
        }

        @Override
        public void succeed() {
            succeed(null);
        }

        @Override
        public void succeed(String message) {
            if (finished.compareAndSet(false, true)) {
                sendResult(command.commandId, "succeeded", message);
                listener.onCommandSucceeded(command.action);
            }
        }

        @Override
        public void fail(String message) {
            if (finished.compareAndSet(false, true)) {
                sendResult(command.commandId, "failed", message);
                listener.onCommandError(command.action, message);
            }
        }
    }

    private void sendResult(String ref, String status, String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ref", ref);
        payload.addProperty("status", status);
        if (message != null) {
            payload.addProperty("message", message.length() > 300 ? message.substring(0, 300) : message);
        }
        send("command.result", payload);
    }

    private static final class IgnoredCompletion implements CommandHandler.Completion {
        @Override
        public void succeed() {
        }

        @Override
        public void fail(String message) {
        }
    }
}
