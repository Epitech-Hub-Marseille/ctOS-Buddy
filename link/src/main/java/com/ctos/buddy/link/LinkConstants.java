package com.ctos.buddy.link;

/** Values shared with the TypeScript contract (ctos-api-contract/src/link/constants.ts). */
public final class LinkConstants {
    public static final int LINK_VERSION = 1;

    /** Largest frame either side accepts, before and after encryption. */
    public static final int MAX_FRAME_BYTES = 64 * 1024;

    /** Picture announced in the capability report. The camera gives 1024x768, the same 4:3 shape. */
    public static final int VIDEO_WIDTH = 480;
    public static final int VIDEO_HEIGHT = 360;
    public static final int VIDEO_MAX_FPS = 5;
    /** Longest base64 picture the contract accepts in video.frame (MAX_VIDEO_FRAME_CHARS). */
    public static final int VIDEO_MAX_BASE64_CHARS = 48_000;
    /** Largest JPEG that stays within that after base64, which writes 4 characters per 3 bytes. */
    public static final int VIDEO_MAX_JPEG_BYTES = VIDEO_MAX_BASE64_CHARS / 4 * 3;
    /** A frame is dropped when this much video is already waiting in the socket queue. */
    public static final long VIDEO_MAX_QUEUED_BYTES = 2L * MAX_FRAME_BYTES;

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
}
