package com.ctos.buddy.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;

/**
 * The robot's ECDSA P-256 identity. The private key is generated inside the Android Keystore and
 * is never exported: the link only needs it to sign, which the Keystore supports. Uninstalling the
 * app deletes the key, so the robot has to be enrolled again.
 */
final class DeviceIdentity {
    private static final String KEY_ALIAS = "ctos-device-identity";
    private static final String PREFS = "ctos-link";
    private static final String PREF_DEVICE_ID_PREFIX = "deviceId:";

    private final SharedPreferences preferences;
    final PrivateKey privateKey;
    final PublicKey publicKey;

    private DeviceIdentity(SharedPreferences preferences, KeyPair keyPair) {
        this.preferences = preferences;
        this.privateKey = keyPair.getPrivate();
        this.publicKey = keyPair.getPublic();
    }

    static DeviceIdentity loadOrCreate(Context context) throws GeneralSecurityException {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                PrivateKey key = (PrivateKey) keyStore.getKey(KEY_ALIAS, null);
                PublicKey publicKey = keyStore.getCertificate(KEY_ALIAS).getPublicKey();
                return new DeviceIdentity(preferences, new KeyPair(publicKey, key));
            }
        } catch (java.io.IOException error) {
            throw new GeneralSecurityException("Cannot open the Android Keystore", error);
        }
        return new DeviceIdentity(preferences, generate());
    }

    private static KeyPair generate() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
        generator.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build());
        return generator.generateKeyPair();
    }

    /**
     * Id assigned at enrollment by the server holding this key, or null before the first enrollment.
     * Kept per server, so going back to an earlier server finds the same enrollment again.
     */
    String deviceId(String serverPublicKey) {
        return preferences.getString(PREF_DEVICE_ID_PREFIX + serverPublicKey, null);
    }

    void saveDeviceId(String serverPublicKey, String deviceId) {
        preferences.edit().putString(PREF_DEVICE_ID_PREFIX + serverPublicKey, deviceId).apply();
    }
}
