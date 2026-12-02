package com.ctos.buddy.link;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import java.util.UUID;

/**
 * Encrypted envelope: {v, id, type, ts, seq, payload}. The Java side only reads the fields it
 * needs and ignores unknown message types, so a newer server does not break an older robot.
 */
final class LinkMessages {
    private LinkMessages() {
    }

    static JsonObject envelope(String type, long seq, JsonObject payload) {
        JsonObject frame = new JsonObject();
        frame.addProperty("v", LinkConstants.LINK_VERSION);
        frame.addProperty("id", UUID.randomUUID().toString());
        frame.addProperty("type", type);
        frame.addProperty("ts", System.currentTimeMillis());
        frame.addProperty("seq", seq);
        frame.add("payload", payload);
        return frame;
    }

    /** Parsed server frame. payload is never null. */
    static final class ServerFrame {
        final String type;
        final JsonObject payload;

        ServerFrame(String type, JsonObject payload) {
            this.type = type;
            this.payload = payload;
        }
    }

    static ServerFrame parseServerFrame(byte[] plain) throws HandshakeException {
        if (plain.length > LinkConstants.MAX_FRAME_BYTES) {
            throw new HandshakeException("Frame too large");
        }
        try {
            JsonElement root = JsonParser.parseString(new String(plain, java.nio.charset.StandardCharsets.UTF_8));
            JsonObject frame = root.getAsJsonObject();
            if (frame.get("v").getAsInt() != LinkConstants.LINK_VERSION) {
                throw new HandshakeException("Unsupported link version");
            }
            JsonObject payload = frame.has("payload") && frame.get("payload").isJsonObject()
                    ? frame.getAsJsonObject("payload") : new JsonObject();
            return new ServerFrame(frame.get("type").getAsString(), payload);
        } catch (JsonSyntaxException | IllegalStateException | NullPointerException error) {
            throw new HandshakeException("Malformed frame", error);
        }
    }
}
