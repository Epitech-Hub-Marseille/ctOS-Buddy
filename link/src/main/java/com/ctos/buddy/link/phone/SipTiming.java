package com.ctos.buddy.link.phone;

/** How messages that need an answer are repeated over UDP (RFC 3261, timers T1, T2 and 64 x T1). */
final class SipTiming {
    static final long FIRST_RESEND_MS = 500;
    private static final long MAX_RESEND_MS = 4_000;
    static final long GIVE_UP_MS = 32_000;

    private SipTiming() {
    }

    static long next(long waitMs) {
        return Math.min(waitMs * 2, MAX_RESEND_MS);
    }
}
