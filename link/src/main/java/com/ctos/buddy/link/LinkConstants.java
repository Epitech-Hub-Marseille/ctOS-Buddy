package com.ctos.buddy.link;

/** Values shared with the TypeScript contract (ctos-api-contract/src/link/constants.ts). */
public final class LinkConstants {
    public static final int LINK_VERSION = 1;

    /** Largest frame either side accepts, before and after encryption. */
    public static final int MAX_FRAME_BYTES = 64 * 1024;

    /** H.264 stream announced in the capability report, the full 4:3 view of the wide angle camera. */
    public static final int VIDEO_WIDTH = 1280;
    public static final int VIDEO_HEIGHT = 960;
    public static final int VIDEO_MAX_FPS = 30;
    public static final int VIDEO_BITS_PER_SECOND = 3_000_000;
    public static final int VIDEO_KEY_PICTURE_SECONDS = 2;
    /** Longest base64 data the contract accepts in video.frame (MAX_VIDEO_FRAME_CHARS). */
    public static final int VIDEO_MAX_BASE64_CHARS = 48_000;
    /** Largest part of a picture that stays within that, base64 writes 4 characters per 3 bytes. */
    public static final int VIDEO_PART_BYTES = VIDEO_MAX_BASE64_CHARS / 4 * 3;
    /** Largest picture the server puts back together (MAX_PICTURE_BYTES in ctos-server). */
    public static final int VIDEO_MAX_PICTURE_BYTES = 512 * 1024;
    /** Pictures are dropped when this much is already waiting to leave, under a second of video. */
    public static final long VIDEO_MAX_QUEUED_BYTES = 256L * 1024;

    /** Largest JPEG accepted for the screen, announced in the capability report. */
    public static final int SCREEN_IMAGE_MAX_BYTES = 256 * 1024;
    /** Largest animated GIF accepted for the screen, announced there too. */
    public static final int SCREEN_ANIMATION_MAX_BYTES = 2 * 1024 * 1024;

    /** Sound both ways: 16 bit little endian PCM, mono. */
    public static final int AUDIO_SAMPLE_RATE = 16_000;
    public static final int AUDIO_BYTES_PER_SECOND = AUDIO_SAMPLE_RATE * 2;
    /** A tenth of a second, the piece the microphone sends and the speaker plays. */
    public static final int AUDIO_PIECE_BYTES = AUDIO_BYTES_PER_SECOND / 10;
    /** Longest sound clip accepted, announced in the capability report. */
    public static final int AUDIO_MAX_CLIP_SECONDS = 30;
    public static final int AUDIO_MAX_CLIP_BYTES = AUDIO_MAX_CLIP_SECONDS * AUDIO_BYTES_PER_SECOND;

    /** Most faces announced in the capability report, the server sends no longer list. */
    public static final int MAX_PEOPLE = 200;

    public static final long BACKOFF_MIN_MS = 1_000;
    public static final long BACKOFF_MAX_MS = 60_000;
    public static final long HANDSHAKE_TIMEOUT_MS = 10_000;

    public static final String SERVER_CONTEXT = "ctos/v1/server\0";
    public static final String DEVICE_CONTEXT = "ctos/v1/device\0";
    public static final String SESSION_INFO = "ctos/v1/session";

    public static final int CLOSE_PROTOCOL_ERROR = 4400;
    public static final int CLOSE_AUTH_FAILED = 4401;
    public static final int CLOSE_REVOKED = 4403;
    public static final int CLOSE_REPLACED = 4409;

    private LinkConstants() {
    }

    /** Largest base64 part of a picture sent for recognition. */
    public static final int FACE_PART_CHARS = 40_000;
}
