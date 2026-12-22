package com.ctos.buddy.app;

/** What became of a maintenance code typed on the robot. The code itself is never kept. */
final class MaintenanceResult {
    enum Kind {
        /** Sent, no answer yet. */
        CHECKING,
        /** The code belongs to an operator or admin. */
        OK,
        WRONG,
        /** Too many wrong codes: the server looks at none for a while. */
        LOCKED,
        /** The robot is not connected to a server, so nothing can be checked. */
        OFFLINE
    }

    final Kind kind;
    /** Who the code belongs to, with OK. */
    final String name;
    /** With LOCKED, how long to wait. */
    final int waitSeconds;
    final long at;

    MaintenanceResult(Kind kind, String name, int waitSeconds, long at) {
        this.kind = kind;
        this.name = name;
        this.waitSeconds = waitSeconds;
        this.at = at;
    }
}
