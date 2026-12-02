package com.ctos.buddy.link;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM with one key per direction. Same framing as the TypeScript SecureChannel:
 * counter (8 bytes, big endian) || ciphertext || tag (16 bytes), AAD = direction label.
 * The receiver requires exactly the next counter value, so replayed, dropped, reordered
 * or reflected frames fail. After an error the channel must be discarded.
 */
public final class SecureChannel {
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;
    private static final int COUNTER_BYTES = 8;
    private static final int IV_BYTES = 12;

    private final SecretKeySpec sendKey;
    private final SecretKeySpec receiveKey;
    private final byte[] sendLabel;
    private final byte[] receiveLabel;
    private long sendCounter = 0;
    private long receiveCounter = 0;

    public SecureChannel(byte[] sendKey, byte[] receiveKey, String sendLabel, String receiveLabel) {
        this.sendKey = new SecretKeySpec(sendKey, "AES");
        this.receiveKey = new SecretKeySpec(receiveKey, "AES");
        this.sendLabel = sendLabel.getBytes(StandardCharsets.UTF_8);
        this.receiveLabel = receiveLabel.getBytes(StandardCharsets.UTF_8);
    }

    /** Callers must serialize encrypt and the socket write, the counter order is the wire order. */
    public synchronized byte[] encrypt(byte[] plaintext) throws HandshakeException {
        long counter = sendCounter++;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, sendKey, new GCMParameterSpec(TAG_BITS, ivFor(counter)));
            cipher.updateAAD(sendLabel);
            byte[] body = cipher.doFinal(plaintext); // ciphertext || tag
            return ByteBuffer.allocate(COUNTER_BYTES + body.length).putLong(counter).put(body).array();
        } catch (GeneralSecurityException error) {
            throw new HandshakeException("Frame encryption failed", error);
        }
    }

    public synchronized byte[] decrypt(byte[] frame) throws HandshakeException {
        if (frame.length < COUNTER_BYTES + TAG_BYTES) {
            throw new HandshakeException("Frame too short");
        }
        long counter = ByteBuffer.wrap(frame, 0, COUNTER_BYTES).getLong();
        if (counter != receiveCounter) {
            throw new HandshakeException("Unexpected frame counter");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, receiveKey, new GCMParameterSpec(TAG_BITS, ivFor(counter)));
            cipher.updateAAD(receiveLabel);
            byte[] plain = cipher.doFinal(frame, COUNTER_BYTES, frame.length - COUNTER_BYTES);
            receiveCounter++;
            return plain;
        } catch (GeneralSecurityException error) {
            throw new HandshakeException("Frame authentication failed", error);
        }
    }

    /** 4 zero bytes then the counter, same as the TypeScript side. */
    private static byte[] ivFor(long counter) {
        return ByteBuffer.allocate(IV_BYTES).putInt(0).putLong(counter).array();
    }
}
