package com.ctos.buddy.link.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SipPhoneTest {
    private static final int ANSWER_AFTER_SECONDS = 1;

    private final Recorder events = new Recorder();
    private FakePbx pbx;
    private SipPhone phone;

    @BeforeEach
    void register() throws Exception {
        pbx = new FakePbx();
        phone = new SipPhone(new PhoneAccount("127.0.0.1", pbx.socket.getLocalPort(), "6001", "secret", ANSWER_AFTER_SECONDS), events);
        phone.start();
        pbx.acceptRegistration();
        events.expect("REGISTERED ");
    }

    @AfterEach
    void close() {
        phone.stop();
        pbx.close();
    }

    @Test
    void rings_answers_by_itself_carries_sound_and_hangs_up() throws Exception {
        SipMessage invite = pbx.invite("call-1");
        pbx.expect("SIP/2.0 180");
        events.expect("RINGING Reception (6002)");
        SipMessage accepted = pbx.expect("SIP/2.0 200");
        assertTrue(accepted.body.contains("RTP/AVP 0"), accepted.body);
        pbx.confirm(invite, accepted);
        events.expect("started");

        phone.sendSound(new byte[2 * RtpStream.SAMPLES_PER_PACKET]);
        assertEquals(12 + RtpStream.SAMPLES_PER_PACKET, pbx.receiveSoundPacket());

        phone.hangUp();
        SipMessage bye = pbx.expect("BYE sip:6002@127.0.0.1");
        assertEquals("call-1", bye.header("Call-ID"));
        assertEquals(accepted.header("To"), bye.header("From"));
        events.expect("ended");
    }

    @Test
    void ends_the_call_when_the_caller_hangs_up() throws Exception {
        SipMessage invite = pbx.invite("call-2");
        pbx.confirm(invite, pbx.expect("SIP/2.0 200"));
        events.expect("started");
        pbx.send(new SipMessage("BYE sip:6001@127.0.0.1 SIP/2.0")
                .add("From", invite.header("From")).add("To", invite.header("To"))
                .add("Call-ID", "call-2").add("CSeq", "2 BYE"));
        pbx.expect("SIP/2.0 200");
        events.expect("ended");
    }

    @Test
    void can_be_declined_while_ringing_so_nobody_listens_in() throws Exception {
        pbx.invite("call-3");
        pbx.expect("SIP/2.0 180");
        phone.hangUp();
        pbx.expect("SIP/2.0 603");
        Thread.sleep(1_000 * ANSWER_AFTER_SECONDS + 200);
        assertTrue(events.seen.indexOf("started") < 0, "answered after being declined");
    }

    @Test
    void turns_calls_away_while_the_robot_must_not_listen() throws Exception {
        events.isWilling = false;
        pbx.invite("call-4");
        pbx.expect("SIP/2.0 480");
    }

    @Test
    void is_busy_for_a_second_caller() throws Exception {
        pbx.invite("call-5");
        pbx.expect("SIP/2.0 180");
        pbx.invite("call-6");
        pbx.expect("SIP/2.0 486");
    }

    private static final class Recorder implements SipPhone.Listener {
        private final LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<>();
        final StringBuilder seen = new StringBuilder();
        volatile boolean isWilling = true;

        void expect(String event) throws InterruptedException {
            String next;
            do {
                next = queue.poll(5, TimeUnit.SECONDS);
                if (next == null) {
                    throw new AssertionError("Missing event " + event + ", saw " + seen);
                }
            } while (!next.equals(event));
        }

        private synchronized void add(String event) {
            seen.append(event).append(';');
            queue.add(event);
        }

        @Override
        public void onState(SipPhone.State state, String detail) {
            add(state + " " + detail);
        }

        @Override
        public boolean canAnswer() {
            return isWilling;
        }

        @Override
        public void onCallStarted(String caller) {
            add("started");
        }

        @Override
        public void onCallEnded() {
            add("ended");
        }

        @Override
        public void onSound(byte[] pcm) {
        }
    }
}
