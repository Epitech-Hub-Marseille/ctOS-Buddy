package com.ctos.buddy.link;

import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Device side of the signed key exchange, a port of DeviceHandshake in
 * ctos-api-contract/src/link/handshake.ts. Flow: hello(), then on the server challenge
 * onChallenge(), which verifies the server and returns the auth message and the channel.
 *
 * The identity private key may live in the Android Keystore: it is only used through
 * java.security.Signature, so it never has to be exportable.
 */
public final class DeviceHandshake {
    private static final int KEY_BYTES = 32;

    private final String deviceId;
    private final PrivateKey identityKey;
    private final PublicKey serverPublicKey;
    private final byte[] nonceA;
    private final KeyPair ephemeral;
    private boolean challengeSeen = false;

    public DeviceHandshake(String deviceId, PrivateKey identityKey, PublicKey serverPublicKey)
            throws GeneralSecurityException {
        this(deviceId, identityKey, serverPublicKey, randomBytes(KEY_BYTES), LinkKeys.generateEcKeyPair());
    }

    /** Fixed nonce and ephemeral key, for tests that replay a recorded server run. */
    DeviceHandshake(String deviceId, PrivateKey identityKey, PublicKey serverPublicKey,
                    byte[] nonceA, KeyPair ephemeral) {
        this.deviceId = deviceId;
        this.identityKey = identityKey;
        this.serverPublicKey = serverPublicKey;
        this.nonceA = nonceA;
        this.ephemeral = ephemeral;
    }

    public JsonObject hello() {
        JsonObject hello = new JsonObject();
        hello.addProperty("type", "hello");
        hello.addProperty("v", LinkConstants.LINK_VERSION);
        hello.addProperty("deviceId", deviceId);
        hello.addProperty("nonceA", base64(nonceA));
        hello.addProperty("ephA", base64(LinkKeys.encodePoint((ECPublicKey) ephemeral.getPublic())));
        return hello;
    }

    /** Result of a successful challenge: the auth message to send and the channel to use afterwards. */
    public static final class Completed {
        public final JsonObject auth;
        public final SecureChannel channel;

        Completed(JsonObject auth, SecureChannel channel) {
            this.auth = auth;
            this.channel = channel;
        }
    }

    public Completed onChallenge(JsonObject challenge) throws HandshakeException {
        if (challengeSeen) {
            throw new HandshakeException("Unexpected challenge");
        }
        challengeSeen = true;
        try {
            byte[] nonceS = decodeField(challenge, "nonceS");
            byte[] ephS = decodeField(challenge, "ephS");
            byte[] serverSignature = decodeField(challenge, "sigS");
            byte[] ephA = LinkKeys.encodePoint((ECPublicKey) ephemeral.getPublic());
            byte[] transcript = transcript(deviceId, nonceA, nonceS, ephA, ephS);

            if (!verify(LinkConstants.SERVER_CONTEXT, transcript, serverSignature, serverPublicKey)) {
                throw new HandshakeException("Server signature invalid, check the provisioned server public key");
            }
            byte[] shared = agree(ephS);
            byte[] signature = sign(LinkConstants.DEVICE_CONTEXT, transcript, identityKey);

            JsonObject auth = new JsonObject();
            auth.addProperty("type", "auth");
            auth.addProperty("sigA", base64(signature));
            return new Completed(auth, deriveChannel(shared, transcript));
        } catch (GeneralSecurityException error) {
            throw new HandshakeException("Handshake crypto failure", error);
        }
    }

    private byte[] agree(byte[] serverPoint) throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(ephemeral.getPrivate());
        agreement.doPhase(LinkKeys.decodePoint(serverPoint), true);
        return agreement.generateSecret();
    }

    /** Each part is length prefixed (4 bytes, big endian) so the transcript parses one way only. */
    static byte[] transcript(String deviceId, byte[] nonceA, byte[] nonceS, byte[] ephA, byte[] ephS) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[][] parts = {deviceId.getBytes(StandardCharsets.UTF_8), nonceA, nonceS, ephA, ephS};
        for (byte[] part : parts) {
            out.write(ByteBuffer.allocate(4).putInt(part.length).array(), 0, 4);
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    /** Domain separated, so a device signature can never be replayed as a server signature. */
    private static byte[] sign(String context, byte[] transcript, PrivateKey key) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(key);
        signature.update(context.getBytes(StandardCharsets.UTF_8));
        signature.update(transcript);
        return signature.sign();
    }

    static boolean verify(String context, byte[] transcript, byte[] signatureBytes, PublicKey key) {
        try {
            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initVerify(key);
            signature.update(context.getBytes(StandardCharsets.UTF_8));
            signature.update(transcript);
            return signature.verify(signatureBytes);
        } catch (GeneralSecurityException error) {
            return false;
        }
    }

    /** HKDF-SHA256 over the ECDH secret, salted with SHA-256(T), split into one key per direction. */
    static SecureChannel deriveChannel(byte[] shared, byte[] transcript) throws GeneralSecurityException {
        byte[] salt = MessageDigest.getInstance("SHA-256").digest(transcript);
        byte[] keys = hkdfSha256(shared, salt, LinkConstants.SESSION_INFO.getBytes(StandardCharsets.UTF_8), 2 * KEY_BYTES);
        byte[] deviceToServer = Arrays.copyOfRange(keys, 0, KEY_BYTES);
        byte[] serverToDevice = Arrays.copyOfRange(keys, KEY_BYTES, 2 * KEY_BYTES);
        return new SecureChannel(deviceToServer, serverToDevice, "c2s", "s2c");
    }

    /** RFC 5869. Written out because neither the JDK nor Android ships an HKDF. */
    static byte[] hkdfSha256(byte[] inputKey, byte[] salt, byte[] info, int length) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] pseudoRandomKey = mac.doFinal(inputKey);

        mac.init(new SecretKeySpec(pseudoRandomKey, "HmacSHA256"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] previous = new byte[0];
        for (int block = 1; output.size() < length; block++) {
            mac.update(previous);
            mac.update(info);
            mac.update((byte) block);
            previous = mac.doFinal();
            output.write(previous, 0, previous.length);
        }
        return Arrays.copyOf(output.toByteArray(), length);
    }

    private static byte[] decodeField(JsonObject json, String name) throws HandshakeException {
        if (!json.has(name) || !json.get(name).isJsonPrimitive()) {
            throw new HandshakeException("Challenge is missing " + name);
        }
        try {
            return Base64.getDecoder().decode(json.get(name).getAsString());
        } catch (IllegalArgumentException error) {
            throw new HandshakeException("Challenge field " + name + " is not base64", error);
        }
    }

    private static String base64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static byte[] randomBytes(int count) {
        byte[] bytes = new byte[count];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }
}
