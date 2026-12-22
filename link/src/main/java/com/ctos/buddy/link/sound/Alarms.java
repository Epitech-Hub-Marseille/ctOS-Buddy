package com.ctos.buddy.link.sound;

/**
 * The alarms of the two emergencies (decision 0023). Built from one short cell that is repeated, so a
 * thirty second alarm costs the same to design as one second. Loud enough to be heard over a room, and LoudnessCap has the last word.
 */
final class Alarms {
    private static final int SHUTDOWN_PEAK = 8_200;
    private static final int LOCKDOWN_PEAK = 6_400;
    private static final int NOTICE_PEAK = 8_200;

    private Alarms() {
    }

    /**
     * AI network isolation: a quick run of six rough beeps, then a rest, once per 1.3 seconds. The beeps sit
     * between 1.2 and 1.8 kHz where a small speaker is loudest, and are crushed so they grate.
     */
    static byte[] shutdown(int rate, int seconds) {
        return repeat(beeps(rate, SHUTDOWN_PEAK), seconds * rate * 2);
    }

    private static byte[] beeps(int rate, int peak) {
        Synth cell = new Synth(rate, 1_300, 31);
        for (int beep = 0; beep < 6; beep++) {
            cell.rough(beep % 2 == 0 ? 1_480 : 1_245, beep * 110, 70, 1, 90, 0.5);
        }
        return cell.crush(2, 12).pcm(peak);
    }

    /**
     * Central lockdown: rougher than the isolation and a little lower. Three hard pulses, then a long growl
     * that is cut up by a fast wobble, in a cell of two seconds that never stops. Quieter than the isolation
     * alarm, but not faint: the first version sat below 150 Hz, which the speaker of the robot does not play.
     */
    static byte[] lockdown(int rate, int seconds) {
        byte[] cell = new Synth(rate, 2_000, 32)
                .rough(392, 0, 130, 1, 70, 0.7)
                .rough(392, 190, 130, 1, 70, 0.7)
                .rough(392, 380, 130, 1, 70, 0.7)
                .rough(262, 700, 1_000, 0.9, 38, 0.95)
                .noise(900, 2_600, 0.8, 700, 1_000, 0.25, 900)
                .crush(3, 6)
                .pcm(LOCKDOWN_PEAK);
        return repeat(cell, seconds * rate * 2);
    }

    /** Somebody is about to enter an emergency code: the isolation beeps for two seconds, a little louder. */
    static byte[] notice(int rate) {
        return repeat(beeps(rate, NOTICE_PEAK), 2 * rate * 2);
    }

    private static byte[] repeat(byte[] cell, int bytes) {
        byte[] out = new byte[bytes];
        for (int at = 0; at < bytes; at += cell.length) {
            System.arraycopy(cell, 0, out, at, Math.min(cell.length, bytes - at));
        }
        return out;
    }
}
