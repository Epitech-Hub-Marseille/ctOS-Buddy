package com.ctos.buddy.link;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class VideoSenderTest {
    private final FakeLink link = new FakeLink();
    private final VideoSender sender = new VideoSender(link);

    @Test
    void splits_a_large_picture_and_marks_the_last_part() {
        byte[] picture = new byte[LinkConstants.VIDEO_PART_BYTES * 2 + 10];
        picture[picture.length - 1] = 42;

        assertEquals(VideoSender.Outcome.SENT, sender.send(picture, true));

        assertEquals(List.of("key", "key", "key end"), link.marks);
        assertArrayEquals(picture, link.bytes.toByteArray());
    }

    @Test
    void after_dropping_a_picture_it_waits_for_a_key_picture() {
        link.queued = LinkConstants.VIDEO_MAX_QUEUED_BYTES + 1;
        assertEquals(VideoSender.Outcome.BACKLOGGED, sender.send(new byte[10], false));
        assertEquals(VideoSender.Outcome.SKIPPED, sender.send(new byte[10], true));

        link.queued = 0;
        assertEquals(VideoSender.Outcome.SKIPPED, sender.send(new byte[10], false));
        assertEquals(VideoSender.Outcome.SENT, sender.send(new byte[10], true));
        assertEquals(VideoSender.Outcome.SENT, sender.send(new byte[10], false));
        assertEquals(2, link.marks.size());
    }

    @Test
    void refuses_a_picture_the_server_would_not_put_together() {
        byte[] picture = new byte[LinkConstants.VIDEO_MAX_PICTURE_BYTES + 1];

        assertEquals(VideoSender.Outcome.BACKLOGGED, sender.send(picture, true));
        assertEquals(0, link.marks.size());
    }

    private static final class FakeLink implements VideoSender.Link {
        final List<String> marks = new ArrayList<>();
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        long queued = 0;

        @Override
        public long queuedBytes() {
            return queued;
        }

        @Override
        public boolean sendVideoPart(String base64, boolean isKey, boolean isEnd) {
            marks.add((isKey ? "key" : "delta") + (isEnd ? " end" : ""));
            byte[] part = Base64.getDecoder().decode(base64);
            bytes.write(part, 0, part.length);
            return true;
        }
    }
}
