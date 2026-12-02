package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SecureChannelTest {
    private SecureChannel device;
    private SecureChannel server;

    @BeforeEach
    void pairChannels() {
        byte[] deviceToServer = new byte[32];
        byte[] serverToDevice = new byte[32];
        Arrays.fill(deviceToServer, (byte) 1);
        Arrays.fill(serverToDevice, (byte) 2);
        device = new SecureChannel(deviceToServer, serverToDevice, "c2s", "s2c");
        server = new SecureChannel(serverToDevice, deviceToServer, "s2c", "c2s");
    }

    @Test
    void delivers_frames_in_both_directions() throws Exception {
        byte[] message = "hello".getBytes(StandardCharsets.UTF_8);

        assertArrayEquals(message, server.decrypt(device.encrypt(message)));
        assertArrayEquals(message, device.decrypt(server.encrypt(message)));
    }

    @Test
    void rejects_a_replayed_frame() throws Exception {
        byte[] frame = device.encrypt(new byte[] {1});
        server.decrypt(frame);

        assertThrows(HandshakeException.class, () -> server.decrypt(frame));
    }

    @Test
    void rejects_a_dropped_frame() throws Exception {
        device.encrypt(new byte[] {1});
        byte[] second = device.encrypt(new byte[] {2});

        assertThrows(HandshakeException.class, () -> server.decrypt(second));
    }

    @Test
    void rejects_a_tampered_frame() throws Exception {
        byte[] frame = device.encrypt(new byte[] {1, 2, 3});
        frame[frame.length - 1] ^= 1;

        assertThrows(HandshakeException.class, () -> server.decrypt(frame));
    }

    @Test
    void rejects_a_reflected_frame() throws Exception {
        byte[] frame = device.encrypt(new byte[] {1});

        assertThrows(HandshakeException.class, () -> device.decrypt(frame));
    }
}
