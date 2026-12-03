package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class VideoLimitsTest {
    @Test
    void largest_picture_part_is_accepted_by_the_contract_and_fits_in_one_link_frame() {
        String data = Base64.getEncoder().encodeToString(new byte[LinkConstants.VIDEO_PART_BYTES]);
        JsonObject payload = new JsonObject();
        payload.addProperty("data", data);
        payload.addProperty("key", false);
        payload.addProperty("end", false);

        int size = LinkMessages.envelope("video.frame", Long.MAX_VALUE, payload).toString().length();

        assertTrue(data.length() <= LinkConstants.VIDEO_MAX_BASE64_CHARS, data.length() + " characters");
        assertTrue(size <= LinkConstants.MAX_FRAME_BYTES, "frame is " + size + " bytes");
    }

    @Test
    void keeps_the_requested_frame_rate_within_what_the_robot_announced() {
        assertEquals(LinkConstants.VIDEO_MAX_FPS, DeviceLinkClient.parseFrameRate(request(60)));
        assertEquals(2, DeviceLinkClient.parseFrameRate(request(2)));
        assertEquals(1, DeviceLinkClient.parseFrameRate(request(0)));
    }

    private static JsonObject request(int framesPerSecond) {
        JsonObject payload = new JsonObject();
        payload.addProperty("fps", framesPerSecond);
        return payload;
    }
}
