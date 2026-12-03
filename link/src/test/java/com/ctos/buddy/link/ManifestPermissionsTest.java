package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

/**
 * BuddyOS rejects a call on a robot resource the app did not declare, without telling the app: the
 * movement just never happens. This reads the app manifest, so it runs without an Android SDK.
 */
class ManifestPermissionsTest {
    private static final String MANIFEST = "../app/src/main/AndroidManifest.xml";
    private static final String[] USED_RESOURCES = {"SPEECH", "WHEELS", "HEAD", "FACE", "LEDS", "SENSOR_MODULE", "VISION"};

    @Test
    void declares_the_microphone() throws IOException {
        String manifest = new String(Files.readAllBytes(Paths.get(MANIFEST)), StandardCharsets.UTF_8);
        assertTrue(manifest.contains("android.permission.RECORD_AUDIO"), "AndroidManifest.xml lacks RECORD_AUDIO");
    }

    @Test
    void declares_every_robot_resource_the_app_uses() throws IOException {
        String manifest = new String(Files.readAllBytes(Paths.get(MANIFEST)), StandardCharsets.UTF_8);
        for (String resource : USED_RESOURCES) {
            String declaration = "<uses-permission android:name=\"com.bfr.buddy.resource." + resource + "\" />";
            assertTrue(manifest.contains(declaration), "AndroidManifest.xml lacks " + resource);
        }
    }
}
