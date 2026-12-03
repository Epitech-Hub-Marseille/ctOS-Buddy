package com.ctos.buddy.link.phone;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Runs the telephone against a real SIP server, for scripts/phone-test.sh. It registers, waits to be
 * called, sends a tone and counts how much of it the server echoes back.
 * Arguments: server, port, extension, password, "hang-up" or "wait" (who ends the call).
 */
public final class PhoneMain {
    private static final int TONE_HERTZ = 440;
    private static final int TONE_AMPLITUDE = 12_000;
    private static final int SAMPLE_RATE = 8_000;
    private static final int CALL_MS = 4_000;
    /** An echo of the tone is at least this loud, silence and line noise are far below. */
    private static final int HEARD_AMPLITUDE = 6_000;
    private static final long WAIT_SECONDS = 60;

    public static void main(String[] args) throws Exception {
        PhoneAccount account = new PhoneAccount(args[0], Integer.parseInt(args[1]), args[2], args[3], 2);
        boolean shouldHangUp = args[4].equals("hang-up");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        long[] loudPackets = new long[1];
        SipPhone phone = new SipPhone(account, new SipPhone.Listener() {
            @Override
            public void onState(SipPhone.State state, String detail) {
                System.out.println("phone " + state + ' ' + detail);
            }

            @Override
            public boolean canAnswer() {
                return true;
            }

            @Override
            public void onCallStarted(String caller) {
                started.countDown();
            }

            @Override
            public void onCallEnded() {
                ended.countDown();
            }

            @Override
            public void onSound(byte[] pcm) {
                if (peak(pcm) > HEARD_AMPLITUDE) {
                    loudPackets[0]++;
                }
            }
        });
        phone.start();
        if (!started.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            fail("no call arrived");
        }
        sendTone(phone, shouldHangUp ? CALL_MS : CALL_MS * 3, ended);
        if (shouldHangUp) {
            phone.hangUp();
        }
        if (!ended.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            fail("the call did not end");
        }
        System.out.println("echoed packets with the tone: " + loudPackets[0]);
        phone.stop();
        Thread.sleep(500);
        if (loudPackets[0] < 50) {
            fail("the tone did not come back");
        }
        System.out.println("phone test ok");
        System.exit(0);
    }

    private static void sendTone(SipPhone phone, int milliseconds, CountDownLatch ended) throws InterruptedException {
        byte[] packet = new byte[RtpStream.SAMPLES_PER_PACKET * 2];
        long sample = 0;
        long next = System.currentTimeMillis();
        for (int sent = 0; sent < milliseconds / 20 && ended.getCount() > 0; sent++) {
            for (int index = 0; index < RtpStream.SAMPLES_PER_PACKET; index++, sample++) {
                int value = (int) (TONE_AMPLITUDE * Math.sin(2 * Math.PI * TONE_HERTZ * sample / SAMPLE_RATE));
                packet[index * 2] = (byte) value;
                packet[index * 2 + 1] = (byte) (value >> 8);
            }
            phone.sendSound(packet);
            next += 20;
            Thread.sleep(Math.max(0, next - System.currentTimeMillis()));
        }
    }

    private static int peak(byte[] pcm) {
        int peak = 0;
        for (int index = 0; index + 1 < pcm.length; index += 2) {
            peak = Math.max(peak, Math.abs((short) ((pcm[index] & 0xFF) | (pcm[index + 1] << 8))));
        }
        return peak;
    }

    private static void fail(String reason) {
        System.out.println("phone test FAILED: " + reason);
        System.exit(1);
    }
}
