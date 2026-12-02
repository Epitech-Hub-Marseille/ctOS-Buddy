package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.io.Reader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Replays a handshake recorded from the TypeScript implementation (tools/make-link-fixture.mjs).
 * If the contract changes the wire format, regenerate the fixture and these tests show what broke.
 */
class DeviceHandshakeTest {
    private JsonObject fixture;
    private PrivateKey identityKey;
    private PublicKey serverKey;
    private KeyPair ephemeral;
    private byte[] nonceA;

    @BeforeEach
    void loadFixture() throws Exception {
        try (Reader reader = new InputStreamReader(
                getClass().getResourceAsStream("/link-fixture.json"), StandardCharsets.UTF_8)) {
            fixture = JsonParser.parseReader(reader).getAsJsonObject();
        }
        identityKey = KeyFactory.getInstance("EC").generatePrivate(
                new PKCS8EncodedKeySpec(decode("devicePrivateKey")));
        serverKey = LinkKeys.decodePublicKey(text("serverPublicKey"));
        nonceA = decode("nonceA");

        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec curve = parameters.getParameterSpec(ECParameterSpec.class);
        PrivateKey ephemeralPrivate = KeyFactory.getInstance("EC").generatePrivate(
                new ECPrivateKeySpec(new BigInteger(1, decode("ephemeralPrivate")), curve));
        ECPublicKey ephemeralPublic = LinkKeys.decodePoint(
                Base64.getDecoder().decode(fixture.getAsJsonObject("hello").get("ephA").getAsString()));
        ephemeral = new KeyPair(ephemeralPublic, ephemeralPrivate);
    }

    private DeviceHandshake replayedDevice() {
        return new DeviceHandshake(text("deviceId"), identityKey, serverKey, nonceA, ephemeral);
    }

    @Test
    void hello_matches_the_typescript_encoding() {
        assertEquals(fixture.getAsJsonObject("hello"), replayedDevice().hello());
    }

    @Test
    void accepts_a_typescript_server_challenge_and_decrypts_its_first_frame() throws Exception {
        DeviceHandshake.Completed completed = replayedDevice().onChallenge(fixture.getAsJsonObject("challenge"));

        byte[] plain = completed.channel.decrypt(decode("serverFrame"));

        JsonObject frame = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("session.ready", frame.get("type").getAsString());
    }

    @Test
    void produces_a_device_signature_the_server_key_registry_would_accept() throws Exception {
        DeviceHandshake.Completed completed = replayedDevice().onChallenge(fixture.getAsJsonObject("challenge"));

        byte[] signature = Base64.getDecoder().decode(completed.auth.get("sigA").getAsString());
        JsonObject hello = fixture.getAsJsonObject("hello");
        JsonObject challenge = fixture.getAsJsonObject("challenge");
        byte[] transcript = DeviceHandshake.transcript(
                text("deviceId"),
                nonceA,
                Base64.getDecoder().decode(challenge.get("nonceS").getAsString()),
                Base64.getDecoder().decode(hello.get("ephA").getAsString()),
                Base64.getDecoder().decode(challenge.get("ephS").getAsString()));
        PublicKey devicePublic = LinkKeys.decodePublicKey(text("devicePublicKey"));

        assertTrue(DeviceHandshake.verify(LinkConstants.DEVICE_CONTEXT, transcript, signature, devicePublic));
    }

    @Test
    void rejects_a_challenge_signed_by_another_server_key() throws Exception {
        PublicKey otherServer = LinkKeys.generateEcKeyPair().getPublic();
        DeviceHandshake device = new DeviceHandshake(text("deviceId"), identityKey, otherServer, nonceA, ephemeral);

        assertThrows(HandshakeException.class, () -> device.onChallenge(fixture.getAsJsonObject("challenge")));
    }

    @Test
    void rejects_a_second_challenge() throws Exception {
        DeviceHandshake device = replayedDevice();
        device.onChallenge(fixture.getAsJsonObject("challenge"));

        assertThrows(HandshakeException.class, () -> device.onChallenge(fixture.getAsJsonObject("challenge")));
    }

    @Test
    void fingerprint_matches_the_typescript_value() throws Exception {
        PublicKey devicePublic = LinkKeys.decodePublicKey(text("devicePublicKey"));

        assertEquals(text("fingerprint"), LinkKeys.fingerprint(devicePublic));
    }

    @Test
    void ephemeral_point_round_trips() throws Exception {
        byte[] point = LinkKeys.encodePoint((ECPublicKey) ephemeral.getPublic());

        assertArrayEquals(point, LinkKeys.encodePoint(LinkKeys.decodePoint(point)));
        assertEquals(65, point.length);
    }

    @Test
    void hkdf_matches_rfc5869_test_case_1() throws Exception {
        byte[] ikm = new byte[22];
        java.util.Arrays.fill(ikm, (byte) 0x0b);
        byte[] salt = hex("000102030405060708090a0b0c");
        byte[] info = hex("f0f1f2f3f4f5f6f7f8f9");

        byte[] okm = DeviceHandshake.hkdfSha256(ikm, salt, info, 42);

        assertArrayEquals(hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"), okm);
    }

    private String text(String name) {
        return fixture.get(name).getAsString();
    }

    private byte[] decode(String name) {
        return Base64.getDecoder().decode(text(name));
    }

    private static byte[] hex(String value) {
        byte[] bytes = new byte[value.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(value.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }
}
