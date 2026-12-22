package com.ctos.buddy.app;

/** What the server answered to the wake-up button, or why nothing was sent. */
final class AiRequestResult {
    enum Kind {
        /** Written to some AIs. */
        SENT,
        /** No AI is set up to receive requests. */
        NO_AI,
        /** Pressed again too soon. */
        WAIT,
        /** The robot is not connected to a server. */
        OFFLINE
    }

    final Kind kind;
    /** AIs it was written to with SENT, seconds to wait with WAIT. */
    final int number;
    final long at;

    AiRequestResult(Kind kind, int number, long at) {
        this.kind = kind;
        this.number = number;
        this.at = at;
    }
}
