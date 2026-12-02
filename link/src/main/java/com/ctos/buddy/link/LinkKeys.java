package com.ctos.buddy.link;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Key encodings used by the device link. Identity keys are ECDSA P-256 and travel as base64 SPKI,
 * ephemeral ECDH keys travel as an uncompressed point (0x04 || X || Y, 65 bytes).
 */
public final class LinkKeys {
    private static final int COORDINATE_BYTES = 32;
    private static final int POINT_BYTES = 1 + 2 * COORDINATE_BYTES;
    private static final String CURVE = "secp256r1";

    private LinkKeys() {
    }

    public static KeyPair generateEcKeyPair() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec(CURVE));
        return generator.generateKeyPair();
    }

    /** Parses a base64 SPKI public key, the format the server stores at enrollment. */
    public static PublicKey decodePublicKey(String base64Spki) throws GeneralSecurityException {
        byte[] der = Base64.getDecoder().decode(base64Spki.trim());
        PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
        if (!(key instanceof ECPublicKey) || !isP256((ECPublicKey) key)) {
            throw new GeneralSecurityException("Identity keys must be ECDSA P-256");
        }
        return key;
    }

    public static String encodePublicKey(PublicKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    /** SHA-256 of the SPKI DER in lowercase hex. The admin compares it at enrollment. */
    public static String fingerprint(PublicKey key) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
        StringBuilder hex = new StringBuilder();
        for (byte value : digest) {
            hex.append(String.format("%02x", value));
        }
        return hex.toString();
    }

    /** "AB12 CD34 ..." for humans, same layout as the console. */
    public static String formatFingerprint(String hex) {
        String upper = hex.toUpperCase();
        StringBuilder grouped = new StringBuilder();
        for (int index = 0; index < upper.length(); index += 4) {
            if (index > 0) {
                grouped.append(' ');
            }
            grouped.append(upper, index, Math.min(index + 4, upper.length()));
        }
        return grouped.toString();
    }

    public static byte[] encodePoint(ECPublicKey key) {
        byte[] point = new byte[POINT_BYTES];
        point[0] = 0x04;
        copyUnsignedFixed(key.getW().getAffineX(), point, 1);
        copyUnsignedFixed(key.getW().getAffineY(), point, 1 + COORDINATE_BYTES);
        return point;
    }

    /** The provider rejects points that are not on the curve when the key is used. */
    public static ECPublicKey decodePoint(byte[] point) throws GeneralSecurityException {
        if (point.length != POINT_BYTES || point[0] != 0x04) {
            throw new GeneralSecurityException("Expected an uncompressed P-256 point");
        }
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, 1 + COORDINATE_BYTES));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(point, 1 + COORDINATE_BYTES, POINT_BYTES));
        ECPublicKeySpec spec = new ECPublicKeySpec(new ECPoint(x, y), p256Parameters());
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(spec);
    }

    private static boolean isP256(ECPublicKey key) throws GeneralSecurityException {
        ECParameterSpec expected = p256Parameters();
        return key.getParams().getCurve().equals(expected.getCurve())
                && key.getParams().getOrder().equals(expected.getOrder());
    }

    private static ECParameterSpec p256Parameters() throws GeneralSecurityException {
        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec(CURVE));
        return parameters.getParameterSpec(ECParameterSpec.class);
    }

    /** BigInteger.toByteArray may add a sign byte or drop leading zeros, a point needs fixed width. */
    private static void copyUnsignedFixed(BigInteger value, byte[] target, int offset) {
        byte[] raw = value.toByteArray();
        int sourceStart = Math.max(0, raw.length - COORDINATE_BYTES);
        int length = raw.length - sourceStart;
        System.arraycopy(raw, sourceStart, target, offset + COORDINATE_BYTES - length, length);
    }
}
