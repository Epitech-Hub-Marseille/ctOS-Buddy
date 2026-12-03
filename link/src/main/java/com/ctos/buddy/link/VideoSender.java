package com.ctos.buddy.link;

import java.util.Arrays;
import java.util.Base64;

/**
 * Puts encoded H.264 pictures on the link. A picture larger than one message is split. Pictures
 * depend on the ones before them, so once one is dropped nothing is sent until the next key picture.
 */
public final class VideoSender {
    public enum Outcome {
        SENT,
        /** This picture was the first one lost: ask the encoder for a key picture. */
        BACKLOGGED,
        /** Dropped while waiting for a key picture. */
        SKIPPED
    }

    /** What the sender needs from the link, DeviceLinkClient in the app. */
    public interface Link {
        long queuedBytes();

        boolean sendVideoPart(String base64, boolean isKey, boolean isEnd);
    }

    private final Link link;
    private boolean isWaitingForKey = false;

    public VideoSender(Link link) {
        this.link = link;
    }

    /** @param accessUnit one Annex B picture, a key picture starts with its parameter sets */
    public synchronized Outcome send(byte[] accessUnit, boolean isKey) {
        if (isWaitingForKey && !isKey) {
            return Outcome.SKIPPED;
        }
        boolean isTooLarge = accessUnit.length > LinkConstants.VIDEO_MAX_PICTURE_BYTES;
        // Checked once per picture: stopping halfway would leave the server with a torn picture.
        if (!isTooLarge && link.queuedBytes() <= LinkConstants.VIDEO_MAX_QUEUED_BYTES && sendParts(accessUnit, isKey)) {
            isWaitingForKey = false;
            return Outcome.SENT;
        }
        boolean wasAlreadyWaiting = isWaitingForKey;
        isWaitingForKey = true;
        return wasAlreadyWaiting ? Outcome.SKIPPED : Outcome.BACKLOGGED;
    }

    private boolean sendParts(byte[] accessUnit, boolean isKey) {
        for (int start = 0; start < accessUnit.length; start += LinkConstants.VIDEO_PART_BYTES) {
            int end = Math.min(accessUnit.length, start + LinkConstants.VIDEO_PART_BYTES);
            String data = Base64.getEncoder().encodeToString(Arrays.copyOfRange(accessUnit, start, end));
            if (!link.sendVideoPart(data, isKey, end == accessUnit.length)) {
                return false;
            }
        }
        return true;
    }
}
